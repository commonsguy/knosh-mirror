package com.commonsware.koogler.app.subcommands

import com.commonsware.koogler.app.FileSink
import com.commonsware.koogler.app.NoOpSink
import com.commonsware.koogler.app.PromptedCommand
import com.github.ajalt.clikt.core.Context
import com.github.ajalt.clikt.parameters.arguments.argument
import com.github.ajalt.clikt.parameters.arguments.multiple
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

/** The command for adding and updating KDoc comments in Kotlin source files. */
internal class KDocs(
  sinkFactory: (logDir: File?, formatter: LogEventFormatter) -> LogSink = { logDir, formatter ->
    if (logDir != null) FileSink(logDir, formatter) else NoOpSink()
  }
) : PromptedCommand(name = "kdocs", sinkFactory = sinkFactory) {
  /** Help text describing this command for agents and users. */
  override fun help(context: Context): String =
    "Add and update KDoc comments in the listed Kotlin source files. " +
      "Identify the agent with **--agentId**. " +
      "Supply one or more FILES as trailing arguments; shell glob expansion is supported."

  /**
   * The list of file paths to process. At least one entry is required. Shell glob expansion is performed by the shell
   * before these arguments reach this command.
   */
  val files: List<String> by argument("FILES", help = "One or more Kotlin files to process").multiple(required = true)

  /** Executes the command. */
  override suspend fun run() {
    super.run()

    val logger = LoggerFactory.get("koogler.kdocs")
    val scope = CoroutineScope(SupervisorJob())
    val ctx =
      LogContext(mapOf("agentId" to agentId, "fileCount" to files.size, "requestId" to UUID.randomUUID().toString()))

    try {
      withLogContext(ctx) {
        val modified = mutableListOf<File>()
        val unmodified = mutableListOf<File>()
        val couldNotProcess = mutableListOf<Pair<String, String>>()

        for (path in files) {
          val file = File(path)
          when {
            !file.exists() -> couldNotProcess += path to "File does not exist"
            file.isDirectory -> couldNotProcess += path to "Path is a directory"
            !file.canRead() -> couldNotProcess += path to "File is not readable"
            else -> unmodified += file
          }
        }

        val report = formatKDocsReport(modified, unmodified, couldNotProcess)
        logger.info {
          "KDocs report: ${modified.size} modified, ${unmodified.size} not modified, " +
            "${couldNotProcess.size} could not process"
        }
        echo(report)
      }
    } finally {
      scope.cancel()
    }
  }
}

private fun formatKDocsReport(
  modified: List<File>,
  unmodified: List<File>,
  couldNotProcess: List<Pair<String, String>>,
): String = buildString {
  appendLine("## Modified (${modified.size})")
  appendLine()
  if (modified.isEmpty()) {
    appendLine("*(none)*")
  } else {
    for (file in modified) appendLine("- `${file.canonicalPath}`")
  }
  appendLine()
  appendLine("## Not Modified (${unmodified.size})")
  appendLine()
  if (unmodified.isEmpty()) {
    appendLine("*(none)*")
  } else {
    for (file in unmodified) appendLine("- `${file.canonicalPath}`")
  }
  appendLine()
  append("## Could Not Process (${couldNotProcess.size})")
  if (couldNotProcess.isNotEmpty()) {
    appendLine()
    appendLine()
    couldNotProcess.forEachIndexed { index, (path, reason) ->
      if (index == couldNotProcess.lastIndex) {
        append("- `$path`: $reason")
      } else {
        appendLine("- `$path`: $reason")
      }
    }
  }
}
