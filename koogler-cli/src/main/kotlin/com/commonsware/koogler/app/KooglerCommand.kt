package com.commonsware.koogler.app

import com.commonsware.koogler.api.AgentListing
import com.commonsware.koogler.api.AgentRunConfig
import com.commonsware.koogler.api.InitResult
import com.commonsware.koogler.api.KooglerApi
import com.commonsware.koogler.api.RetryPolicy
import com.commonsware.koogler.api.initKooglerConfig
import com.github.ajalt.clikt.command.SuspendingCliktCommand
import com.github.ajalt.clikt.command.main
import com.github.ajalt.clikt.core.UsageError
import com.github.ajalt.clikt.core.subcommands
import com.github.ajalt.clikt.parameters.options.convert
import com.github.ajalt.clikt.parameters.options.default
import com.github.ajalt.clikt.parameters.options.flag
import com.github.ajalt.clikt.parameters.options.option
import com.github.ajalt.clikt.parameters.options.versionOption
import com.github.ajalt.clikt.parameters.types.defaultStdin
import com.github.ajalt.clikt.parameters.types.inputStream
import dev.shivathapaa.logger.api.LogLevel
import dev.shivathapaa.logger.api.LoggerFactory
import dev.shivathapaa.logger.core.LogContext
import dev.shivathapaa.logger.core.LogContextHolder
import dev.shivathapaa.logger.core.LoggerConfig
import dev.shivathapaa.logger.formatters.LogEventFormatter
import dev.shivathapaa.logger.formatters.LogFormatters
import dev.shivathapaa.logger.sink.LogSink
import java.io.File
import java.util.UUID
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

private val compactLogFormat: LogEventFormatter = LogFormatters.compact(showEmoji = true)

/**
 * The root CLI command for the Koogler application.
 *
 * Provides options for logging configuration (`--log-dir`, `--log-level`, `--log-format`) and tool call logging
 * (`--log-full-tool-calls`). The `--log-dir` option directs log output to a file; `--log-level` controls verbosity;
 * `--log-format` selects the output format; and `--log-full-tool-calls` disables redaction of long content fields in
 * tool call logs.
 *
 * @param sinkFactory Creates the [LogSink] for this run. Receives the resolved log directory (or `null` if `--log-dir`
 *   was not supplied) and the resolved log formatter. Override in tests to inject a
 *   [dev.shivathapaa.logger.sink.TestSink].
 */
class KooglerCommand(
  private val sinkFactory: (logDir: File?, formatter: LogEventFormatter) -> LogSink = { logDir, formatter ->
    if (logDir != null) FileSink(logDir, formatter) else NoOpSink()
  }
) : SuspendingCliktCommand(name = "koogler") {
  init {
    versionOption(KooglerCommand::class.java.getPackage()?.implementationVersion ?: "dev")
  }

  /** The directory in which log files are written, or `null` when logging to a file is disabled. */
  val logDir: File? by option("--log-dir").convert { File(it) }

  /** The minimum log level that is emitted. Events below this level are silently dropped. */
  val logLevel: LogLevel by
    option("--log-level")
      .convert { value ->
        LogLevel.entries.find { it.name.equals(value, ignoreCase = true) }
          ?: fail("Invalid log level '$value'. Valid values: ${LogLevel.entries.map { it.name }}")
      }
      .default(LogLevel.WARN)

  /**
   * The formatter applied to each log event before it is written to the sink. Accepted values: `compact`, `default`,
   * `json`, `pretty`.
   */
  val logFormat: LogEventFormatter by
    option("--log-format")
      .convert { value ->
        when (value.lowercase()) {
          "compact" -> compactLogFormat
          "default" -> LogFormatters.default(showEmoji = true)
          "json" -> LogFormatters.json(showEmoji = false)
          "pretty" -> LogFormatters.pretty(showEmoji = true)
          else -> fail("Invalid log format '$value'. Valid values: compact, default, json, pretty")
        }
      }
      .default(compactLogFormat)

  /**
   * When `true`, tool call arguments and results are logged in full without redaction. When `false` (default), fields
   * that typically hold large amounts of text are replaced with a char-count placeholder.
   */
  val logFullToolCalls: Boolean by option("--log-full-tool-calls").flag(default = false)

  /** Installs the logger configuration so subcommands can use it. */
  override suspend fun run() {
    val sink = sinkFactory(logDir, logFormat)
    val config = LoggerConfig.Builder().minLevel(logLevel).addSink(sink).build()

    LoggerFactory.install(config)
  }

  /** The command for having agents execute prompts */
  internal class Agent(
    private val dispatcher: CoroutineDispatcher = Dispatchers.Default,
    private val executor: suspend (String, String, CoroutineScope, AgentRunConfig) -> String? =
      { prompt, agentId, scope, config ->
        KooglerApi(scope).use { api -> api.runPrompt(prompt, agentId, config) }
      },
  ) : PromptedCommand() {
    /** The prompt text, read from the `--prompt` option or stdin. */
    val prompt by option().inputStream().defaultStdin()

    /** Executes the command. */
    override suspend fun run() {
      val logger = LoggerFactory.get("koogler.agent")
      val scope = CoroutineScope(SupervisorJob())
      val text = prompt.bufferedReader().use { it.readText() }.trim()
      val ctx = LogContext(mapOf("agentId" to id, "prompt" to text, "requestId" to UUID.randomUUID().toString()))

      val logFullToolCalls = (currentContext.parent?.command as? KooglerCommand)?.logFullToolCalls ?: false
      val job =
        LogContextHolder.withContext(ctx) {
          scope.launch(dispatcher) {
            val start = System.currentTimeMillis()
            val response =
              executor(
                text,
                id,
                scope,
                AgentRunConfig(
                  logFullToolCalls = logFullToolCalls,
                  maxIterations = maxIterations,
                  retryPolicy = RetryPolicy(maxRetries, retryDelayMs, exponentialBackoff),
                ),
              )
            val elapsed = System.currentTimeMillis() - start

            logger.info(attrs = { attr("elapsed_ms", elapsed) }) { response.orEmpty() }
            echo(response)
          }
        }

      try {
        job.join()
      } finally {
        scope.cancel()
      }
    }
  }

  /**
   * The command for listing all defined agents.
   *
   * Prints the agents directory path and, for each agent, its name, model, and (if present) description, formatted as
   * light Markdown.
   *
   * @param executor a suspending function that returns the [AgentListing]; override in tests to inject a pre-built
   *   listing without hitting the filesystem
   */
  class ListAgents(
    private val executor: suspend () -> AgentListing = {
      val scope = CoroutineScope(SupervisorJob())
      try {
        KooglerApi(scope).use { it.listAgents() }
      } finally {
        scope.cancel()
      }
    }
  ) : SuspendingCliktCommand(name = "list-agents") {
    /** Executes the command. */
    override suspend fun run() {
      val listing = executor()
      echo(formatListing(listing))
    }
  }

  /**
   * The command for creating a default Koogler configuration file.
   *
   * Writes a JSON file containing all config defaults to either the global config location
   * (`~/.config/koogler/koogler.json`) or the local project config location (`.koogler.json`) depending on whether
   * `--global` is supplied.
   *
   * @param executor a function that performs the write and returns an [InitResult]; override in tests to inject a
   *   result without hitting the filesystem
   */
  class Init(private val executor: (Boolean) -> InitResult = { global -> initKooglerConfig(global) }) :
    SuspendingCliktCommand() {
    /** When `true`, writes to the global config location; otherwise writes to the local location. */
    val global by option("--global").flag(default = false)

    /** Executes the command. */
    override suspend fun run() {
      when (val result = executor(global)) {
        is InitResult.Success -> echo("Config written to ${result.path}")
        is InitResult.Failure -> throw UsageError(result.message)
      }
    }
  }
}

private fun formatListing(listing: AgentListing): String = buildString {
  appendLine("**Agents directory:** ${listing.agentsDir}")
  if (listing.agents.isEmpty() && listing.errors.isEmpty()) {
    appendLine()
    append("*No agents defined.*")
  } else {
    for (agent in listing.agents) {
      appendLine()
      appendLine("## ${agent.name}")
      agent.description?.let { appendLine("- **Description:** $it") }
      appendLine("- **Model:** ${agent.model}")
    }
    for (error in listing.errors) {
      appendLine()
      appendLine("## ${error.name}")
      append("- **Error:** ${error.message}")
    }
  }
}

/**
 * Entry point for the Koogler application.
 *
 * @param args command-line arguments passed to the CLI
 */
@Suppress("RedundantSuspendModifier") // needed until we move to Detekt 2.0.0 or higher
suspend fun main(args: Array<String>) {
  KooglerCommand().subcommands(KooglerCommand.Agent(), KooglerCommand.ListAgents(), KooglerCommand.Init()).main(args)
}
