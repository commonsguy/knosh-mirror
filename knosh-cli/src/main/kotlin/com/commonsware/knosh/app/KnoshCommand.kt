package com.commonsware.knosh.app

import com.commonsware.knosh.api.KnoshApi
import com.commonsware.knosh.app.subcommands.Init
import com.commonsware.knosh.app.subcommands.KDocs
import com.commonsware.knosh.app.subcommands.ListAgents
import com.commonsware.knosh.app.subcommands.ListCommands
import com.commonsware.knosh.app.subcommands.ListTools
import com.commonsware.knosh.app.subcommands.Prompt
import com.commonsware.knosh.commands.CommandLoadException
import com.commonsware.knosh.commands.CommandSpec
import com.github.ajalt.clikt.command.SuspendingCliktCommand
import com.github.ajalt.clikt.command.main
import com.github.ajalt.clikt.core.Context
import com.github.ajalt.clikt.core.installMordantMarkdown
import com.github.ajalt.clikt.core.subcommands
import com.github.ajalt.clikt.parameters.options.versionOption
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import okio.Path.Companion.toPath

/** The root CLI command for the Knosh application. */
class KnoshCommand : SuspendingCliktCommand(name = "knosh") {
  init {
    versionOption(KnoshCommand::class.java.getPackage()?.implementationVersion ?: "dev")
  }

  /** Help text describing this command for agents and users. */
  override fun help(context: Context): String =
    "Run prompts against AI agents configured in the Knosh agents directory. " +
      "Use **--help** on any subcommand for details, for example **knosh prompt --help**."

  /** No-op; logging is configured by each subcommand via [PromptedCommand.run]. */
  override suspend fun run() = Unit
}

/**
 * Builds the root [KnoshCommand] with all built-in and file-defined subcommands registered.
 *
 * File-defined commands are loaded from the configured (or overridden) commands directory and validated against the
 * agents directory. Throws [CommandLoadException] if any command file is invalid.
 *
 * @param testCommandsDir overrides the configured commands directory; used in tests only
 * @param testAgentsDir overrides the configured agents directory; used in tests only
 * @param fileCommandFactory produces a [FilePromptedCommand] for each loaded [CommandSpec]; override in tests to inject
 *   a test executor
 */
internal suspend fun buildRootCommand(
  testCommandsDir: java.nio.file.Path? = null,
  testAgentsDir: java.nio.file.Path? = null,
  fileCommandFactory: (CommandSpec) -> FilePromptedCommand = { FilePromptedCommand(it) },
): KnoshCommand {
  val command = KnoshCommand()

  if (System.console() != null) {
    command.installMordantMarkdown()
  }

  val builtIns: List<SuspendingCliktCommand> =
    listOf(Init(), KDocs(), ListAgents(), ListCommands(), ListTools(), Prompt())
  val reservedNames: Set<String> = builtIns.map { it.commandName }.toSet()

  val scope = CoroutineScope(SupervisorJob())
  val fileCommands: List<CommandSpec> =
    try {
      KnoshApi(scope).use { api ->
        api.loadCommandSpecs(
          reservedNames = reservedNames,
          testCommandsDir = testCommandsDir?.toString()?.toPath(),
          testAgentsDir = testAgentsDir?.toString()?.toPath(),
        )
      }
    } finally {
      scope.cancel()
    }

  val dynamic = fileCommands.map { fileCommandFactory(it) }
  val merged = (builtIns + dynamic).sortedBy { it.commandName }

  command.subcommands(merged)

  return command
}

/**
 * Entry point for the Knosh application.
 *
 * @param args command-line arguments passed to the CLI
 */
@Suppress("RedundantSuspendModifier") // needed until we move to Detekt 2.0.0 or higher
suspend fun main(args: Array<String>) {
  try {
    buildRootCommand().main(args)
  } catch (e: CommandLoadException) {
    e.errors.forEach { System.err.println("Error: ${it.message}") }
    kotlin.system.exitProcess(1)
  }
}
