package com.commonsware.knosh.app.subcommands

import com.commonsware.knosh.agents.AgentRunConfig
import com.commonsware.knosh.agents.AgentRunMetrics
import com.commonsware.knosh.agents.McpSessions
import com.commonsware.knosh.api.PromptRunConfig
import com.commonsware.knosh.api.RetryPolicy
import com.commonsware.knosh.app.AgentPromptExecutor
import com.commonsware.knosh.app.FileSink
import com.commonsware.knosh.app.InternalPromptedCommand
import com.commonsware.knosh.app.NoOpSink
import com.commonsware.knosh.app.agentPromptExecutor
import com.commonsware.knosh.app.consoleIsInteractive
import com.commonsware.knosh.app.defaultCloseMcpSessions
import com.commonsware.knosh.app.defaultOpenMcpSessions
import com.github.ajalt.clikt.core.Context
import com.github.ajalt.clikt.core.UsageError
import com.github.ajalt.clikt.parameters.arguments.argument
import com.github.ajalt.clikt.parameters.arguments.multiple
import com.github.ajalt.clikt.parameters.options.option
import com.github.ajalt.clikt.parameters.types.inputStream
import dev.shivathapaa.logger.core.LogContext
import dev.shivathapaa.logger.coroutines.withLogContext
import dev.shivathapaa.logger.formatters.LogEventFormatter
import dev.shivathapaa.logger.sink.LogSink
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import okio.Path

/** The command for having agents execute prompts. */
internal class Prompt(
  defaultAgentId: String? = null,
  sinkFactory: (logDir: Path?, formatter: LogEventFormatter) -> LogSink = { logDir, formatter ->
    if (logDir != null) FileSink(logDir, formatter) else NoOpSink()
  },
  interactive: Boolean = consoleIsInteractive(),
  private val executor: AgentPromptExecutor = agentPromptExecutor(),
  mcpSessionsOpener: suspend (agentId: String, scope: CoroutineScope) -> McpSessions = ::defaultOpenMcpSessions,
  mcpSessionsCloser: suspend (McpSessions) -> Unit = ::defaultCloseMcpSessions,
) :
  InternalPromptedCommand(
    defaultAgentId = defaultAgentId,
    sinkFactory = sinkFactory,
    interactive = interactive,
    mcpSessionsOpener = mcpSessionsOpener,
    mcpSessionsCloser = mcpSessionsCloser,
  ) {
  /** Help text describing this command for agents and users. */
  override fun help(context: Context): String =
    "Execute a prompt using a named agent and print the response to stdout. " +
      "Identify the agent with **--agentId**. " +
      "Supply the prompt as a trailing argument, via **--promptFile** (a file path or `-` for stdin), " +
      "or pipe it to stdin."

  /** Path to a file to read as the prompt, or `-` for stdin. Null when not supplied. */
  val promptFile by
    option("--promptFile", help = "Path to a file to read as the prompt, or `-` to read from stdin. Defaults to stdin.")
      .inputStream()

  /**
   * Inline prompt text supplied as trailing arguments. Empty when not supplied; multiple words are joined with spaces.
   */
  val promptArgs: List<String> by argument("prompt").multiple()

  internal fun stdinSubmitHint(osName: String = System.getProperty("os.name", "").lowercase()): String {
    return when {
      osName.startsWith("mac") || osName.startsWith("linux") -> "Enter then Ctrl+D"
      osName.startsWith("windows") -> "Ctrl+Z then Enter"
      else -> "Enter then Ctrl+D (macOS/Linux) or Ctrl+Z then Enter (Windows)"
    }
  }

  /** Executes the command. */
  override suspend fun run() {
    super.run()

    val scope = CoroutineScope(SupervisorJob())
    val text: String =
      when {
        promptFile != null && promptArgs.isNotEmpty() ->
          throw UsageError("cannot specify both --promptFile and a prompt argument")
        promptFile != null -> {
          @Suppress("UnsafeCallOnNullableType") promptFile!!.bufferedReader().use { it.readText() }.trim()
        }
        promptArgs.isNotEmpty() -> promptArgs.joinToString(" ").trim()
        else -> {
          if (System.console() != null) {
            echo("Reading prompt from stdin. Type your prompt, then press ${stdinSubmitHint()} to submit.", err = true)
          }
          System.`in`.bufferedReader().use { it.readText() }.trim()
        }
      }
    val ctx = LogContext(mapOf("agentId" to agentId, "requestId" to UUID.randomUUID().toString()))

    try {
      withLogContext(ctx) {
        var capturedMetrics: AgentRunMetrics? = null
        val statusLine = newStatusLine(effectiveParallel = 1)
        val response =
          withMcpSessions(agentId, scope) { sessions ->
            executor(
              text,
              agentId,
              scope,
              AgentRunConfig(
                logFullToolCalls = logFullToolCalls,
                maxIterations = maxIterations,
                temperature = temperature,
              ),
              PromptRunConfig(
                logFullPrompts = logFullPrompts,
                retryPolicy = RetryPolicy(maxRetries, retryDelayMs, exponentialBackoff),
              ),
              sessions.toolRegistry,
              { capturedMetrics = it },
              statusLine?.let { line -> { line.update(it) } },
            )
          }

        statusLine?.clear()
        echo(response)

        if (benchmarkEnabled()) {
          capturedMetrics?.let {
            echo("---", err = true)
            echo(it.format(), err = true)
          }
        }
      }
    } finally {
      scope.cancel()
    }
  }
}
