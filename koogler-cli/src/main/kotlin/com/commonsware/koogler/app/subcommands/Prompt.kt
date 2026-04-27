package com.commonsware.koogler.app.subcommands

import com.commonsware.koogler.api.AgentRunConfig
import com.commonsware.koogler.api.KooglerApi
import com.commonsware.koogler.api.RetryPolicy
import com.commonsware.koogler.app.FileSink
import com.commonsware.koogler.app.NoOpSink
import com.commonsware.koogler.app.PromptedCommand
import com.github.ajalt.clikt.core.Context
import com.github.ajalt.clikt.core.UsageError
import com.github.ajalt.clikt.parameters.arguments.argument
import com.github.ajalt.clikt.parameters.arguments.multiple
import com.github.ajalt.clikt.parameters.options.option
import com.github.ajalt.clikt.parameters.types.inputStream
import dev.shivathapaa.logger.api.LoggerFactory
import dev.shivathapaa.logger.core.LogContext
import dev.shivathapaa.logger.coroutines.withLogContext
import dev.shivathapaa.logger.formatters.LogEventFormatter
import dev.shivathapaa.logger.sink.LogSink
import java.io.File
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel

/** The command for having agents execute prompts. */
internal class Prompt(
  sinkFactory: (logDir: File?, formatter: LogEventFormatter) -> LogSink = { logDir, formatter ->
    if (logDir != null) FileSink(logDir, formatter) else NoOpSink()
  },
  private val executor: suspend (String, String, CoroutineScope, AgentRunConfig) -> String? =
    { prompt, agentId, scope, config ->
      KooglerApi(scope).use { api -> api.runPrompt(prompt, agentId, config) }
    },
) : PromptedCommand(sinkFactory = sinkFactory) {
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

  /** Executes the command. */
  override suspend fun run() {
    super.run()

    val logger = LoggerFactory.get("koogler.agent")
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
            val osName = System.getProperty("os.name", "").lowercase()
            val submitHint =
              when {
                osName.startsWith("mac") || osName.startsWith("linux") -> "Enter then Ctrl+D"
                osName.startsWith("windows") -> "Ctrl+Z then Enter"
                else -> "Enter then Ctrl+D (macOS/Linux) or Ctrl+Z then Enter (Windows)"
              }
            echo("Reading prompt from stdin. Type your prompt, then press $submitHint to submit.", err = true)
          }
          System.`in`.bufferedReader().use { it.readText() }.trim()
        }
      }
    val ctx = LogContext(mapOf("agentId" to agentId, "prompt" to text, "requestId" to UUID.randomUUID().toString()))

    try {
      withLogContext(ctx) {
        val start = System.currentTimeMillis()
        val response =
          executor(
            text,
            agentId,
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
    } finally {
      scope.cancel()
    }
  }
}
