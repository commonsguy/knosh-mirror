package com.commonsware.knosh.app

import com.commonsware.knosh.agents.AIAgentFactory
import com.commonsware.knosh.agents.AgentConfigException
import com.commonsware.knosh.agents.KnoshConfigException
import com.commonsware.knosh.api.KnoshApi
import com.commonsware.knosh.app.subcommands.AddMcp
import com.commonsware.knosh.app.subcommands.Init
import com.commonsware.knosh.app.subcommands.KDocs
import com.commonsware.knosh.app.subcommands.ListAgents
import com.commonsware.knosh.app.subcommands.ListCommands
import com.commonsware.knosh.app.subcommands.ListMcp
import com.commonsware.knosh.app.subcommands.ListTools
import com.commonsware.knosh.app.subcommands.McpInfo
import com.commonsware.knosh.app.subcommands.Prompt
import com.commonsware.knosh.app.subcommands.Update
import com.commonsware.knosh.commands.CommandLoadException
import com.commonsware.knosh.commands.CommandSpec
import com.commonsware.knosh.common.RuntimeContext
import com.github.ajalt.clikt.command.SuspendingCliktCommand
import com.github.ajalt.clikt.command.main
import com.github.ajalt.clikt.core.Context
import com.github.ajalt.clikt.core.installMordantMarkdown
import com.github.ajalt.clikt.core.subcommands
import com.github.ajalt.clikt.parameters.options.versionOption
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel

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
 * File-defined commands are loaded from the configured commands directory and validated against the agents directory.
 * Throws [CommandLoadException] if any command file is invalid.
 *
 * @param context the [RuntimeContext] supplying the [FileSystem] used for all I/O; inject a test context in tests
 * @param fileCommandFactory produces a [FilePromptedCommand] for each loaded [CommandSpec]; override in tests to inject
 *   a test executor
 * @param consoleAvailable reports whether the process is attached to an interactive console; override in tests to
 *   exercise both arms without a real console
 */
internal suspend fun buildRootCommand(
  context: RuntimeContext = RuntimeContext(),
  fileCommandFactory: ((CommandSpec) -> FilePromptedCommand)? = null,
  consoleAvailable: () -> Boolean = { System.console() != null },
): KnoshCommand {
  val command = KnoshCommand()

  if (consoleAvailable()) {
    command.installMordantMarkdown()
  }

  val reservedNames: Set<String> =
    listOf(
        AddMcp(),
        Init(),
        KDocs(),
        ListAgents(),
        ListCommands(),
        ListMcp(),
        ListTools(),
        McpInfo(),
        Prompt(),
        Update(),
      )
      .map { it.commandName }
      .toSet()

  val scope = CoroutineScope(SupervisorJob())
  val defaultAgentId: String?
  val fileCommands: List<CommandSpec>

  try {
    val factory = AIAgentFactory(scope, context = context)

    fileCommands = KnoshApi(scope, factory = factory).use { api -> api.loadCommandSpecs(reservedNames = reservedNames) }
    defaultAgentId = factory.defaultAgentId()

    if (defaultAgentId != null) {
      try {
        factory.validateDefaultAgent(defaultAgentId)
      } catch (e: AgentConfigException) {
        throw KnoshConfigException("defaultAgentId '$defaultAgentId' in knosh.json cannot be used: ${e.message}", e)
      }
    }
  } finally {
    scope.cancel()
  }

  val builtIns: List<SuspendingCliktCommand> =
    listOf(
      AddMcp(),
      Init(),
      KDocs(defaultAgentId = defaultAgentId),
      ListAgents(),
      ListCommands(),
      ListMcp(),
      ListTools(),
      McpInfo(),
      Prompt(defaultAgentId = defaultAgentId),
      Update(),
    )
  val effectiveFactory: (CommandSpec) -> FilePromptedCommand =
    fileCommandFactory ?: { spec -> FilePromptedCommand(spec, defaultAgentId = defaultAgentId) }
  val dynamic = fileCommands.map { effectiveFactory(it) }
  val merged = (builtIns + dynamic).sortedBy { it.commandName }

  command.subcommands(merged)

  return command
}

/** The subcommand invoked when the user supplies arguments that do not name a recognized subcommand. */
private const val DEFAULT_COMMAND_NAME = "prompt"

/**
 * Root-level flags that must reach the root command rather than the default subcommand, so that `knosh --help` and
 * `knosh --version` continue to report root help and the version instead of being rerouted to [DEFAULT_COMMAND_NAME].
 */
private val ROOT_PASSTHROUGH_FLAGS = setOf("--help", "-h", "--version")

/**
 * Rewrites [args] to invoke the [DEFAULT_COMMAND_NAME] subcommand when the user supplied arguments that begin with
 * neither a recognized subcommand nor a root-level help/version flag.
 *
 * A bare invocation (no arguments) is left unchanged so the root help is shown; only arguments that clearly target a
 * command are rerouted to the default. This lets `knosh "some prompt"` behave like `knosh prompt "some prompt"` while
 * `knosh`, `knosh --help`, and `knosh list-agents` are untouched.
 *
 * @param args the raw command-line arguments
 * @param knownCommandNames the names of every registered subcommand
 * @return [args] unchanged, or a new array with [DEFAULT_COMMAND_NAME] prepended
 */
@Suppress("detekt:SpreadOperator")
internal fun applyDefaultCommand(args: Array<String>, knownCommandNames: Set<String>): Array<String> {
  val first = args.firstOrNull()

  return when {
    first == null || first in knownCommandNames || first in ROOT_PASSTHROUGH_FLAGS -> args
    else -> arrayOf(DEFAULT_COMMAND_NAME, *args)
  }
}

/**
 * Runs the Knosh application: builds the root command, dispatches [args], and reports command-load and config errors to
 * stderr.
 *
 * @param args command-line arguments passed to the CLI
 * @param context the [RuntimeContext] supplying the [FileSystem] used for all I/O; inject a test context in tests
 * @param exit invoked with `1` when a [CommandLoadException] or [KnoshConfigException] is caught; defaults to
 *   [kotlin.system.exitProcess]; override in tests to observe the exit code without terminating the process
 */
internal suspend fun runKnosh(
  args: Array<String>,
  context: RuntimeContext = RuntimeContext(),
  exit: (Int) -> Unit = { kotlin.system.exitProcess(it) },
) {
  try {
    buildRootCommand(context = context).let {
      it.main(applyDefaultCommand(args, it.registeredSubcommandNames().toSet()))
    }
  } catch (e: CommandLoadException) {
    e.errors.forEach { System.err.println("Error: ${it.message}") }
    exit(1)
  } catch (e: KnoshConfigException) {
    System.err.println("Error: ${e.message}")
    exit(1)
  }
}

/**
 * Entry point for the Knosh application.
 *
 * @param args command-line arguments passed to the CLI
 */
@Suppress("RedundantSuspendModifier") // needed until we move to Detekt 2.0.0 or higher
suspend fun main(args: Array<String>) = runKnosh(args)
