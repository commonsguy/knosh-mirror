package com.commonsware.knosh.app.subcommands

import com.commonsware.knosh.api.KnoshApi
import com.commonsware.knosh.api.UpdateResult
import com.github.ajalt.clikt.command.SuspendingCliktCommand
import com.github.ajalt.clikt.core.Context
import com.github.ajalt.clikt.core.UsageError
import com.github.ajalt.clikt.parameters.options.flag
import com.github.ajalt.clikt.parameters.options.option
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking

/**
 * The command for refreshing the user's commands directory with bundled commands.
 *
 * For each bundled command:
 * - If the bundled file has no parseable `version:` it is ignored.
 * - If the on-disk copy is absent, the bundled copy is installed (unless `--no-install` is supplied).
 * - If the on-disk copy has no parseable `version:` it is assumed user-modified and is left alone.
 * - If the bundled version is newer, the on-disk copy is overwritten.
 *
 * @param executor a function that performs the update and returns an [UpdateResult]; override in tests
 */
internal class Update(
  private val executor: (installNew: Boolean, dryRun: Boolean, bundled: Map<String, String>) -> UpdateResult =
    { installNew, dryRun, bundled ->
      val scope = CoroutineScope(SupervisorJob())

      try {
        runBlocking { KnoshApi(scope).use { api -> api.updatePrepackagedCommands(bundled, installNew, dryRun) } }
      } finally {
        scope.cancel()
      }
    }
) : SuspendingCliktCommand() {
  /** Help text describing this command for agents and users. */
  override fun help(context: Context): String =
    "Refresh the commands directory with bundled file-defined commands shipped in this Knosh release. " +
      "Replaces older on-disk copies with newer bundled copies, leaves user-modified copies alone, " +
      "and (unless **--no-install** is supplied) installs any bundled commands not yet on disk."

  /** When `true`, only update existing on-disk commands; do not install bundled commands that are not yet on disk. */
  val noInstall: Boolean by
    option("--no-install", help = "Only update existing on-disk commands; do not install missing bundled commands.")
      .flag(default = false)

  /** When `true`, no files are written; the output describes what would have happened. */
  val dryRun: Boolean by
    option("--dry-run", help = "Preview what would be installed or updated without writing any files.").flag()

  /** Executes the command. */
  override suspend fun run() {
    val bundled = loadBundledCommands()

    when (val result = executor(!noInstall, dryRun, bundled)) {
      is UpdateResult.Success -> {
        echo("Updating ${result.commandsDir}")

        for (outcome in result.outcomes) {
          echo(outcome.message)
        }
      }
      is UpdateResult.Failure -> throw UsageError(result.message)
    }
  }
}
