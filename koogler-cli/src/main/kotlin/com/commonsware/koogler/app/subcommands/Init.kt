package com.commonsware.koogler.app.subcommands

import com.commonsware.koogler.api.InitResult
import com.commonsware.koogler.api.initKooglerConfig
import com.github.ajalt.clikt.command.SuspendingCliktCommand
import com.github.ajalt.clikt.core.Context
import com.github.ajalt.clikt.core.UsageError
import com.github.ajalt.clikt.parameters.options.flag
import com.github.ajalt.clikt.parameters.options.option

/**
 * The command for creating a default Koogler configuration file.
 *
 * Writes a JSON file containing all config defaults to either the global config location
 * (`~/.config/koogler/koogler.json`) or the local project config location (`.koogler.json`) depending on whether
 * `--global` is supplied.
 *
 * @param executor a function that performs the write and returns an [InitResult]; override in tests to inject a result
 *   without hitting the filesystem
 */
internal class Init(private val executor: (Boolean) -> InitResult = { global -> initKooglerConfig(global) }) :
  SuspendingCliktCommand() {
  /** Help text describing this command for agents and users. */
  override fun help(context: Context): String =
    "Write a default Koogler configuration file. " +
      "Use **--global** to write to `~/.config/koogler/koogler.json` for user-wide settings, " +
      "or omit it to write `.koogler.json` in the current directory."

  /** When `true`, writes to the global config location; otherwise writes to the local location. */
  val global by
    option(
        "--global",
        help = "Write to `~/.config/koogler/koogler.json` instead of `.koogler.json` in the current directory.",
      )
      .flag(default = false)

  /** Executes the command. */
  override suspend fun run() {
    when (val result = executor(global)) {
      is InitResult.Success -> echo("Config written to ${result.path}")
      is InitResult.Failure -> throw UsageError(result.message)
    }
  }
}
