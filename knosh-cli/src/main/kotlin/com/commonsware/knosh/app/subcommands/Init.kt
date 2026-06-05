package com.commonsware.knosh.app.subcommands

import com.commonsware.knosh.api.InitResult
import com.commonsware.knosh.api.initKnoshConfig
import com.github.ajalt.clikt.command.SuspendingCliktCommand
import com.github.ajalt.clikt.core.Context
import com.github.ajalt.clikt.core.UsageError
import com.github.ajalt.clikt.parameters.options.flag
import com.github.ajalt.clikt.parameters.options.option
import okio.FileSystem

private val BUNDLED_COMMAND_NAMES = listOf("review-plan.md")

/**
 * Loads all bundled command files from the classpath at `knosh/bundled-commands/<name>`.
 *
 * Returns a map of filename to file content. Filenames whose classpath resource cannot be found are silently omitted.
 */
private fun loadBundledCommands(): Map<String, String> =
  BUNDLED_COMMAND_NAMES.mapNotNull { name ->
      val content = Init::class.java.getResourceAsStream("/knosh/bundled-commands/$name")?.bufferedReader()?.readText()

      content?.let { name to it }
    }
    .toMap()

/**
 * The command for creating a default Knosh configuration file.
 *
 * Writes a JSON file containing all config defaults to either the global config location (`~/.config/knosh/knosh.json`)
 * or the local project config location (`.knosh.json`) depending on whether `--global` is supplied.
 *
 * When `--global` is supplied and the config file already exists, the write is skipped but the commands directory is
 * updated with any newly bundled commands that are not already present.
 *
 * @param executor a function that performs the write and returns an [InitResult]; override in tests to inject a result
 *   without hitting the filesystem
 */
internal class Init(
  private val executor: (Boolean, Map<String, String>) -> InitResult = { global, commands ->
    initKnoshConfig(global, FileSystem.SYSTEM, commands)
  }
) : SuspendingCliktCommand() {
  /** Help text describing this command for agents and users. */
  override fun help(context: Context): String =
    "Write a default Knosh configuration file. " +
      "Use **--global** to write to `~/.config/knosh/knosh.json` for user-wide settings, " +
      "or omit it to write `.knosh.json` in the current directory."

  /** When `true`, writes to the global config location; otherwise writes to the local location. */
  val global by
    option(
        "--global",
        help = "Write to `~/.config/knosh/knosh.json` instead of `.knosh.json` in the current directory.",
      )
      .flag(default = false)

  /** Executes the command. */
  override suspend fun run() {
    val bundled = loadBundledCommands()

    when (val result = executor(global, bundled)) {
      is InitResult.Success -> {
        if (result.configWritten) {
          echo("Config written to ${result.path}")
        } else {
          echo("Config already exists at ${result.path}")
        }

        result.agentsDir?.let { echo("Agents directory created at $it") }
        result.commandsDir?.let { echo("Commands directory created at $it") }

        for (cmd in result.copiedCommands) {
          echo("Installed pre-packaged command: ${cmd.name}")
        }
      }
      is InitResult.Failure -> throw UsageError(result.message)
    }
  }
}
