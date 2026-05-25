package com.commonsware.knosh.app

import com.commonsware.knosh.app.subcommands.Init
import com.commonsware.knosh.app.subcommands.KDocs
import com.commonsware.knosh.app.subcommands.ListAgents
import com.commonsware.knosh.app.subcommands.Prompt
import com.github.ajalt.clikt.command.SuspendingCliktCommand
import com.github.ajalt.clikt.command.main
import com.github.ajalt.clikt.core.Context
import com.github.ajalt.clikt.core.installMordantMarkdown
import com.github.ajalt.clikt.core.subcommands
import com.github.ajalt.clikt.parameters.options.versionOption

/** The root CLI command for the Knosh application. */
class KnoshCommand : SuspendingCliktCommand(name = "knosh") {
  init {
    versionOption(KnoshCommand::class.java.getPackage()?.implementationVersion ?: "dev")
  }

  /** Help text describing this command for agents and users. */
  override fun help(context: Context): String =
    "Run prompts against AI agents configured in the Knosh agents directory. " +
      "Use **prompt** to execute a prompt, **list-agents** to see available agents, " +
      "and **init** to create a configuration file. Use **--help** for any command to " +
      "get help in using that command, such as **knosh prompt --help**."

  /** No-op; logging is configured by each subcommand via [PromptedCommand.run]. */
  override suspend fun run() = Unit
}

/**
 * Entry point for the Knosh application.
 *
 * @param args command-line arguments passed to the CLI
 */
@Suppress("RedundantSuspendModifier") // needed until we move to Detekt 2.0.0 or higher
suspend fun main(args: Array<String>) {
  val command = KnoshCommand()

  if (System.console() != null) {
    command.installMordantMarkdown()
  }

  // keep subcommands in alphabetical order, for the benefit of generated help
  command.subcommands(Init(), ListAgents(), KDocs(), Prompt()).main(args)
}
