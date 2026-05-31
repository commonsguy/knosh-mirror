package com.commonsware.knosh.app

import com.github.ajalt.clikt.parameters.options.option
import com.github.ajalt.clikt.parameters.options.required
import dev.shivathapaa.logger.formatters.LogEventFormatter
import dev.shivathapaa.logger.sink.LogSink
import java.io.File

/**
 * Knosh subcommand base for built-in commands that require an explicit `--agentId`.
 *
 * @param name the name of the command as it appears in help output; inferred from the class name when `null`
 * @param sinkFactory creates the [LogSink] for this run; see [PromptedCommand]
 */
internal open class InternalPromptedCommand(
  name: String? = null,
  sinkFactory: (logDir: File?, formatter: LogEventFormatter) -> LogSink = { logDir, formatter ->
    if (logDir != null) FileSink(logDir, formatter) else NoOpSink()
  },
) : PromptedCommand(name = name, sinkFactory = sinkFactory) {
  /** The ID of the agent to use. Required. */
  val agentId: String by
    option("--agentId", help = "The name of the agent to use, matching an agent ID in the agents directory.").required()
}
