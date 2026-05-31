package com.commonsware.knosh.app

import com.commonsware.knosh.api.AgentRunConfig
import com.commonsware.knosh.api.KnoshApi
import com.commonsware.knosh.api.RetryPolicy
import com.commonsware.knosh.commands.CommandSpec
import com.github.ajalt.clikt.core.Context
import com.github.ajalt.clikt.core.UsageError
import com.github.ajalt.clikt.parameters.arguments.argument
import com.github.ajalt.clikt.parameters.arguments.multiple
import com.github.ajalt.clikt.parameters.options.option
import dev.shivathapaa.logger.core.LogContext
import dev.shivathapaa.logger.coroutines.withLogContext
import dev.shivathapaa.logger.formatters.LogEventFormatter
import dev.shivathapaa.logger.sink.LogSink
import java.io.File
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel

/**
 * Knosh subcommand backing a single file-defined command.
 *
 * The Markdown body in [command] is the prompt. The `agent` frontmatter value is the default agent ID, but `--agentId`
 * overrides it. All [PromptedCommand] options apply.
 *
 * @param command the parsed file-defined command this instance executes
 * @param sinkFactory creates the [LogSink] for this run; override in tests
 * @param executor runs the prompt against the agent; injected for testing
 */
internal class FilePromptedCommand(
  private val command: CommandSpec,
  sinkFactory: (logDir: File?, formatter: LogEventFormatter) -> LogSink = { logDir, formatter ->
    if (logDir != null) FileSink(logDir, formatter) else NoOpSink()
  },
  private val executor: suspend (String, String, CoroutineScope, AgentRunConfig) -> String? =
    { prompt, agentId, scope, config ->
      KnoshApi(scope).use { api -> api.runPrompt(prompt, agentId, config) }
    },
) : PromptedCommand(name = command.name, sinkFactory = sinkFactory) {
  override fun help(context: Context): String = command.description ?: "Run the '${command.name}' file-defined command."

  /** Optional agent ID override; falls back to the value in the command's frontmatter when absent. */
  val agentIdOption: String? by
    option("--agentId", help = "Override the agent ID from the command file. Default: '${command.agentId}'.")

  /** Reject trailing positional arguments. */
  val extraArgs: List<String> by argument("extra").multiple()

  override suspend fun run() {
    super.run()

    if (extraArgs.isNotEmpty()) throw UsageError("'${command.name}' does not accept positional arguments")

    val resolvedAgent = agentIdOption ?: command.agentId
    val ctx = LogContext(mapOf("agentId" to resolvedAgent, "requestId" to UUID.randomUUID().toString()))
    val scope = CoroutineScope(SupervisorJob())

    try {
      withLogContext(ctx) {
        val response =
          executor(
            command.promptBody,
            resolvedAgent,
            scope,
            AgentRunConfig(
              logFullPrompts = logFullPrompts,
              logFullToolCalls = logFullToolCalls,
              maxIterations = maxIterations,
              retryPolicy = RetryPolicy(maxRetries, retryDelayMs, exponentialBackoff),
              temperature = temperature,
            ),
          )

        echo(response)
      }
    } finally {
      scope.cancel()
    }
  }
}
