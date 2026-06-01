package com.commonsware.knosh.api

import ai.koog.agents.core.agent.AIAgent
import com.commonsware.knosh.agents.AIAgentFactory
import com.commonsware.knosh.agents.AgentEntryResult
import com.commonsware.knosh.agents.KnoshException
import com.commonsware.knosh.commands.CommandListing
import com.commonsware.knosh.commands.CommandListingEntry
import com.commonsware.knosh.commands.CommandSpec
import com.commonsware.knosh.commands.loadCommandSpecs
import dev.shivathapaa.logger.api.LoggerFactory
import java.io.Closeable
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import okio.Path

private const val LONG_PROMPT_THRESHOLD = 200
private const val PROMPT_PREFIX_LENGTH = 80

@Suppress("ReturnCount")
private fun maybeRedact(text: String, full: Boolean): String {
  if (full) return text
  val newlineIndex = text.indexOf('\n')
  val hasNewline = newlineIndex >= 0
  val isLong = text.length > LONG_PROMPT_THRESHOLD
  if (!hasNewline && !isLong) return text
  val cutAt =
    when {
      hasNewline && isLong -> minOf(newlineIndex, PROMPT_PREFIX_LENGTH)
      hasNewline -> newlineIndex
      else -> PROMPT_PREFIX_LENGTH
    }
  return "${text.take(cutAt)}<redacted: ${text.length} chars>"
}

/**
 * Main entry point for running AI agent prompts via Koog.
 *
 * **Instantiation cost:** this class is designed to be cheap to construct. The config-loading coroutine is launched
 * eagerly but does not block the constructor. Do not add blocking I/O, expensive computation, or long-lived allocations
 * to the constructor; callers such as the `kdocs` subcommand create one instance per file when processing multiple
 * files with the default executor.
 *
 * @param scope the coroutine scope used for the config-loading task; must outlive this instance
 * @param dispatcher the coroutine dispatcher used for tool I/O operations
 * @param factory the [AIAgentFactory] used to build agents; defaults to a new instance backed by [scope] and
 *   [dispatcher]
 */
public class KnoshApi(
  scope: CoroutineScope,
  dispatcher: CoroutineDispatcher = Dispatchers.IO,
  private val factory: AIAgentFactory = AIAgentFactory(scope, dispatcher),
) : Closeable {
  private val logger = LoggerFactory.get("knosh.api")
  private val promptLogger = LoggerFactory.get("knosh.prompt")

  /**
   * Runs the given [prompt] through an AI agent and returns the result.
   *
   * Logs the prompt input at INFO before execution and the response at INFO after successful execution. Each entry
   * includes the [agentId] as a structured attribute; the response entry also includes `elapsed_ms`. When
   * [AgentRunConfig.logFullPrompts] is `false` (the default), texts are truncated — at the first newline if one is
   * present, otherwise at 200 characters (showing only the first 80) — so that each log entry occupies a single line.
   *
   * Catches [KnoshException] and returns the exception message without retrying, because these exceptions indicate
   * problems with Knosh configuration or tool execution that will not resolve on retry. Any other [Throwable] is
   * retried up to [AgentRunConfig.retryPolicy]`.maxRetries` times with the delay and backoff strategy specified in
   * [AgentRunConfig.retryPolicy]. After all retries are exhausted, logs at ERROR severity and returns the exception
   * message.
   *
   * @param prompt the prompt text to send to the agent
   * @param agentId the identifier of the agent configuration to use
   * @param config execution-tuning options (logging, iteration limit, retry policy, tool allowlist); defaults to
   *   [AgentRunConfig] defaults
   * @param buildAgent a suspending function that receives the agent ID and returns a configured [AIAgent]; defaults to
   *   delegating to [factory]
   * @return the agent's response as a string, or an error message if the agent configuration is invalid or an
   *   unexpected error occurs
   */
  public suspend fun runPrompt(
    prompt: String,
    agentId: String,
    config: AgentRunConfig = AgentRunConfig(),
    buildAgent: suspend (String) -> AIAgent<String, String> = {
      factory.buildAgent(
        it,
        logFullToolCalls = config.logFullToolCalls,
        maxIterations = config.maxIterations,
        allowedToolIds = config.allowedToolIds,
        temperature = config.temperature,
      )
    },
  ): String {
    val start = System.currentTimeMillis()
    promptLogger.info(attrs = { attr("agentId", agentId) }) { "prompt: ${maybeRedact(prompt, config.logFullPrompts)}" }

    var attempt = 0

    while (true) {
      val result = runCatching { buildAgent(agentId).run(prompt) }
      val exc = result.exceptionOrNull()

      if (result.isSuccess || exc is KnoshException || attempt >= config.retryPolicy.maxRetries) {
        val elapsed = System.currentTimeMillis() - start

        return result
          .getOrElse { t ->
            val fallback =
              if (t is KnoshException) "Unexpected error from agent '$agentId'"
              else "Unexpected error running agent '$agentId'"
            logAndReturn(t, fallback)
          }
          .also { response ->
            if (result.isSuccess) {
              promptLogger.info(
                attrs = {
                  attr("agentId", agentId)
                  attr("elapsed_ms", elapsed)
                }
              ) {
                "response: ${maybeRedact(response, config.logFullPrompts)}"
              }
            }
          }
      }

      logger.warn(throwable = exc) { "Agent '$agentId' attempt ${attempt + 1} failed, will retry" }
      attempt++
      delay(computeRetryDelay(config.retryPolicy, attempt).milliseconds)
    }
  }

  private fun computeRetryDelay(retryPolicy: RetryPolicy, attempt: Int): Long =
    if (retryPolicy.exponentialBackoff) retryPolicy.retryDelayMs shl (attempt - 1) else retryPolicy.retryDelayMs

  /**
   * Lists all valid, enabled agents in the configured agents directory.
   *
   * @param testAgentsDir overrides the configured directory; used in tests only; defaults to `null`
   * @return an [AgentListing] containing the directory path, the summaries of all discovered agents, and any parse
   *   errors for files whose YAML could not be decoded
   */
  public suspend fun listAgents(testAgentsDir: Path? = null): AgentListing =
    factory.listAgents(testAgentsDir).let { (dirStr, results) ->
      AgentListing(
        agentsDir = dirStr,
        agents =
          results.filterIsInstance<AgentEntryResult.Valid>().map {
            AgentSummary(name = it.entry.name, description = it.entry.description, model = it.entry.model)
          },
        errors =
          results.filterIsInstance<AgentEntryResult.ParseError>().map {
            AgentError(name = it.name, message = it.message)
          },
      )
    }

  /**
   * Lists all tools registered in the application, with per-agent access summaries.
   *
   * @param testAgentsDir overrides the configured agents directory; used in tests only; defaults to `null`
   * @return a [ToolListing] containing a [ToolSummary] for each registered tool, sorted by ID
   */
  public suspend fun listTools(testAgentsDir: Path? = null): ToolListing {
    val (_, agentPermissions) = factory.listAgentPermissions(testAgentsDir)
    return buildToolListing(agentPermissions)
  }

  /**
   * Loads file-defined command specs from the configured commands directory.
   *
   * Validates each command's `agent` frontmatter value against the set of known agent IDs discovered in the configured
   * agents directory. Returns a sorted list when all files are valid; throws
   * [com.commonsware.knosh.commands.CommandLoadException] aggregating every error when any file is invalid.
   *
   * @param reservedNames command names that must not be used by file-defined commands (e.g. built-in command names)
   * @param testCommandsDir overrides the configured commands directory; used in tests only; defaults to `null`
   * @param testAgentsDir overrides the configured agents directory; used in tests only; defaults to `null`
   * @return the sorted list of [CommandSpec] objects
   */
  public suspend fun loadCommandSpecs(
    reservedNames: Set<String>,
    testCommandsDir: Path? = null,
    testAgentsDir: Path? = null,
  ): List<CommandSpec> {
    val (_, agentIds) = factory.listKnownAgentIds(testAgentsDir)
    val (_, commandsDir) = factory.resolveCommandsDir(testCommandsDir)

    return loadCommandSpecs(java.nio.file.Path.of(commandsDir.toString()), agentIds, reservedNames)
  }

  /**
   * Lists file-defined commands and returns a [CommandListing] with the resolved commands directory and all entries.
   *
   * @param reservedNames command names that must not be used by file-defined commands (e.g. built-in command names)
   * @param testCommandsDir overrides the configured commands directory; used in tests only; defaults to `null`
   * @param testAgentsDir overrides the configured agents directory; used in tests only; defaults to `null`
   * @return a [CommandListing] containing the resolved directory path and the sorted list of command entries
   */
  public suspend fun listCommandSpecs(
    reservedNames: Set<String>,
    testCommandsDir: Path? = null,
    testAgentsDir: Path? = null,
  ): CommandListing {
    val (resolvedDir, _) = factory.resolveCommandsDir(testCommandsDir)
    val cmds = loadCommandSpecs(reservedNames, testCommandsDir, testAgentsDir)

    return CommandListing(
      commandsDir = resolvedDir,
      commands = cmds.map { CommandListingEntry(it.name, it.description, it.agentId) },
    )
  }

  private fun logAndReturn(t: Throwable, fallback: String): String {
    val msg = t.message ?: fallback
    logger.error(throwable = t) { msg }
    return msg
  }

  override fun close() {
    factory.close()
  }
}
