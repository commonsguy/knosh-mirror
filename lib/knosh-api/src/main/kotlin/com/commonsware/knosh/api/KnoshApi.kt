package com.commonsware.knosh.api

import ai.koog.agents.core.agent.AIAgent
import ai.koog.agents.core.tools.ToolRegistry
import com.commonsware.knosh.agents.AIAgentFactory
import com.commonsware.knosh.agents.AgentEntryResult
import com.commonsware.knosh.agents.AgentRunConfig
import com.commonsware.knosh.agents.AgentRunMetrics
import com.commonsware.knosh.agents.AgentStatus
import com.commonsware.knosh.agents.KnoshException
import com.commonsware.knosh.agents.LocalMcpServerEntry
import com.commonsware.knosh.agents.McpServerResolution
import com.commonsware.knosh.agents.McpServerStartupException
import com.commonsware.knosh.agents.McpSessions
import com.commonsware.knosh.agents.RemoteMcpServerEntry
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

/** Projects a resolved MCP server into its api-level [McpServerSummary] view. */
internal fun McpServerResolution.toMcpServerSummary(): McpServerSummary =
  when (val entry = server) {
    is LocalMcpServerEntry ->
      McpServerSummary(
        name = entry.name,
        type = entry.type,
        command = entry.command,
        enabled = entry.enabled,
        environmentCount = entry.environment.size,
        url = null,
        headerCount = 0,
        timeout = entry.timeout,
        effectiveEnabled = effectiveEnabled,
        overridden = overridden,
      )
    is RemoteMcpServerEntry ->
      McpServerSummary(
        name = entry.name,
        type = entry.type,
        command = emptyList(),
        enabled = entry.enabled,
        environmentCount = 0,
        url = entry.url,
        headerCount = entry.headers.size,
        timeout = entry.timeout,
        effectiveEnabled = effectiveEnabled,
        overridden = overridden,
      )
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
   * [PromptRunConfig.logFullPrompts] is `false` (the default), texts are truncated — at the first newline if one is
   * present, otherwise at 200 characters (showing only the first 80) — so that each log entry occupies a single line.
   *
   * Catches [KnoshException] and returns the exception message without retrying, because these exceptions indicate
   * problems with Knosh configuration or tool execution that will not resolve on retry. Any other [Throwable] is
   * retried up to [PromptRunConfig.retryPolicy]`.maxRetries` times with the delay and backoff strategy specified in
   * [PromptRunConfig.retryPolicy]. After all retries are exhausted, logs at ERROR severity and returns the exception
   * message.
   *
   * When [onMetrics] is non-null and the agent run succeeds, the callback is invoked with accumulated [AgentRunMetrics]
   * before this function returns. The callback fires once per successful run; it does not fire on retry attempts that
   * failed or when the agent throws.
   *
   * @param prompt the prompt text to send to the agent
   * @param agentId the identifier of the agent configuration to use
   * @param agentConfig agent-execution tuning (tool-call logging, iteration limit, tool allowlist, temperature, command
   *   permissions, external directories); defaults to [AgentRunConfig] defaults
   * @param promptConfig API-layer tuning (full-prompt logging, retry policy); defaults to [PromptRunConfig] defaults
   * @param onMetrics optional callback invoked with collected metrics after a successful agent run; `null` disables
   *   metrics collection
   * @param onStatus optional callback invoked with each [AgentStatus] as the run progresses; `null` disables status
   *   reporting
   * @param mcpTools tools discovered from connected MCP servers, namespaced by server handle; forwarded to the default
   *   [buildAgent]; defaults to [ToolRegistry.EMPTY]
   * @param buildAgent a suspending function that receives the agent ID and returns a configured [AIAgent]; defaults to
   *   delegating to [factory]
   * @return the agent's response as a string, or an error message if the agent configuration is invalid or an
   *   unexpected error occurs
   */
  public suspend fun runPrompt(
    prompt: String,
    agentId: String,
    agentConfig: AgentRunConfig = AgentRunConfig(),
    promptConfig: PromptRunConfig = PromptRunConfig(),
    onMetrics: ((AgentRunMetrics) -> Unit)? = null,
    onStatus: ((AgentStatus) -> Unit)? = null,
    mcpTools: ToolRegistry = ToolRegistry.EMPTY,
    buildAgent: suspend (String) -> AIAgent<String, String> = {
      factory.buildAgent(it, agentConfig, mcpTools = mcpTools, onMetrics = onMetrics, onStatus = onStatus)
    },
  ): String {
    val start = System.currentTimeMillis()

    promptLogger.info(attrs = { attr("agentId", agentId) }) {
      "prompt: ${maybeRedact(prompt, promptConfig.logFullPrompts)}"
    }

    var attempt = 0

    while (true) {
      val result = runCatching { buildAgent(agentId).run(prompt) }
      val exc = result.exceptionOrNull()

      if (result.isSuccess || exc is KnoshException || attempt >= promptConfig.retryPolicy.maxRetries) {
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
                "response: ${maybeRedact(response, promptConfig.logFullPrompts)}"
              }
            }
          }
      }

      logger.warn(throwable = exc) { "Agent '$agentId' attempt ${attempt + 1} failed, will retry" }
      attempt++
      delay(computeRetryDelay(promptConfig.retryPolicy, attempt).milliseconds)
    }
  }

  private fun computeRetryDelay(retryPolicy: RetryPolicy, attempt: Int): Long =
    if (retryPolicy.exponentialBackoff) retryPolicy.retryDelayMs shl (attempt - 1) else retryPolicy.retryDelayMs

  /**
   * Lists all valid, enabled agents in the configured agents directory.
   *
   * @return an [AgentListing] containing the directory path, the summaries of all discovered agents, and any parse
   *   errors for files whose YAML could not be decoded
   */
  public suspend fun listAgents(): AgentListing =
    factory.listAgents().let { (dirStr, results) ->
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
   * Lists all MCP servers configured under `mcp` in the loaded configuration, with effective per-agent enabled state.
   *
   * @param agentId the agent to resolve `mcp:` overrides for; `null` to use the configured default agent
   * @return an [McpListing] containing a [McpServerSummary] for each configured server, sorted by name, and the
   *   resolved agent id
   */
  public suspend fun listMcpServers(agentId: String? = null): McpListing {
    val (resolvedAgentId, resolutions) = factory.resolveMcpServers(agentId)

    return McpListing(servers = resolutions.map { it.toMcpServerSummary() }, agentId = resolvedAgentId)
  }

  /**
   * Probes one configured MCP server: resolves it against [agentId]'s `mcp:` overrides, then — unless it is effectively
   * disabled and [force] is `false` — connects, discovers its tools, and disconnects.
   *
   * @param name the server handle to probe
   * @param agentId the agent to resolve `mcp:` overrides for; `null` to use the configured default agent
   * @param force probe an effectively-disabled server instead of refusing
   * @param timeoutOverrideSeconds when non-null, replaces the server's own startup timeout budget
   * @return the [McpProbe] for [name]
   */
  public suspend fun probeMcpServer(
    name: String,
    agentId: String? = null,
    force: Boolean = false,
    timeoutOverrideSeconds: Int? = null,
  ): McpProbe = factory.probeMcpServer(name, agentId, force, timeoutOverrideSeconds).toMcpProbe()

  /**
   * Lists all tools registered in the application, with per-agent access summaries.
   *
   * @return a [ToolListing] containing a [ToolSummary] for each registered tool, sorted by ID
   */
  public suspend fun listTools(): ToolListing {
    val (_, agentPermissions) = factory.listAgentPermissions()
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
   * @return the sorted list of [CommandSpec] objects
   */
  public suspend fun loadCommandSpecs(reservedNames: Set<String>): List<CommandSpec> {
    val (_, agentIds) = factory.listKnownAgentIds()
    val (_, commandsDir) = factory.resolveCommandsDir()

    return loadCommandSpecs(
      commandsDir,
      agentIds,
      reservedNames,
      factory.knownToolNames,
      factory.context.fileSystem,
      factory.context.userHome.toString(),
    )
  }

  /**
   * Lists file-defined commands and returns a [CommandListing] with the resolved commands directory and all entries.
   *
   * @param reservedNames command names that must not be used by file-defined commands (e.g. built-in command names)
   * @return a [CommandListing] containing the resolved directory path and the sorted list of command entries
   */
  public suspend fun listCommandSpecs(reservedNames: Set<String>): CommandListing {
    val (resolvedDir, _) = factory.resolveCommandsDir()
    val cmds = loadCommandSpecs(reservedNames)

    return CommandListing(
      commandsDir = resolvedDir,
      commands = cmds.map { CommandListingEntry(it.name, it.description, it.agentId) },
    )
  }

  /**
   * Updates the user's commands directory with bundled commands per the rules in [updatePrepackagedCommands].
   *
   * @param bundled a map of filename → bundled file content
   * @param installNew when `true`, bundled commands not yet on disk are installed; when `false`, they are skipped
   * @param dryRun when `true`, no writes are performed
   * @return [UpdateResult.Success] with the resolved commands directory and per-command outcomes, or
   *   [UpdateResult.Failure] with a message
   */
  public suspend fun updatePrepackagedCommands(
    bundled: Map<String, String>,
    installNew: Boolean,
    dryRun: Boolean,
  ): UpdateResult {
    val (_, commandsDir) = factory.resolveCommandsDir()

    return updatePrepackagedCommands(commandsDir, bundled, installNew, dryRun, factory.context.fileSystem)
  }

  /**
   * Opens a live MCP session for each MCP server resolved for [agentId] whose effective enabled state is `true`,
   * spawning its process and completing its MCP handshake.
   *
   * @param agentId the agent to resolve `mcp:` overrides for
   * @return the [McpSessions] of every session successfully opened
   * @throws McpServerStartupException if a `required` server fails to start
   */
  public suspend fun openMcpSessions(agentId: String): McpSessions = factory.openMcpSessions(agentId)

  private fun logAndReturn(t: Throwable, fallback: String): String {
    val msg = t.message ?: fallback
    logger.error(throwable = t) { msg }
    return msg
  }

  override fun close() {
    factory.close()
  }
}
