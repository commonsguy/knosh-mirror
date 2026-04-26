package com.commonsware.koogler.app

import com.commonsware.koogler.api.AgentListing
import com.commonsware.koogler.api.AgentRunConfig
import com.commonsware.koogler.api.InitResult
import com.commonsware.koogler.api.KooglerApi
import com.commonsware.koogler.api.RetryPolicy
import com.commonsware.koogler.api.initKooglerConfig
import com.github.ajalt.clikt.command.SuspendingCliktCommand
import com.github.ajalt.clikt.command.main
import com.github.ajalt.clikt.core.Context
import com.github.ajalt.clikt.core.UsageError
import com.github.ajalt.clikt.core.installMordantMarkdown
import com.github.ajalt.clikt.core.subcommands
import com.github.ajalt.clikt.parameters.arguments.argument
import com.github.ajalt.clikt.parameters.arguments.multiple
import com.github.ajalt.clikt.parameters.options.flag
import com.github.ajalt.clikt.parameters.options.option
import com.github.ajalt.clikt.parameters.options.versionOption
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

/** The root CLI command for the Koogler application. */
class KooglerCommand : SuspendingCliktCommand(name = "koogler") {
  init {
    versionOption(KooglerCommand::class.java.getPackage()?.implementationVersion ?: "dev")
  }

  /** Help text describing this command for agents and users. */
  override fun help(context: Context): String =
    "Run prompts against AI agents configured in the Koogler agents directory. " +
      "Use **prompt** to execute a prompt, **list-agents** to see available agents, " +
      "and **init** to create a configuration file. Use **--help** for any command to " +
      "get help in using that command, such as **koogler prompt --help**."

  /** No-op; logging is configured by each subcommand via [PromptedCommand.run]. */
  override suspend fun run() = Unit

  /** The command for having agents execute prompts */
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
      option(
          "--promptFile",
          help = "Path to a file to read as the prompt, or `-` to read from stdin. Defaults to stdin.",
        )
        .inputStream()

    /**
     * Inline prompt text supplied as trailing arguments. Empty when not supplied; multiple words are joined with
     * spaces.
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
      val ctx = LogContext(mapOf("agentId" to id, "prompt" to text, "requestId" to UUID.randomUUID().toString()))

      try {
        withLogContext(ctx) {
          val start = System.currentTimeMillis()
          val response =
            executor(
              text,
              id,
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

  /**
   * The command for listing all defined agents.
   *
   * Prints the agents directory path and, for each agent, its name, model, and (if present) description, formatted as
   * light Markdown.
   *
   * @param executor a suspending function that returns the [AgentListing]; override in tests to inject a pre-built
   *   listing without hitting the filesystem
   */
  class ListAgents(
    private val executor: suspend () -> AgentListing = {
      val scope = CoroutineScope(SupervisorJob())
      try {
        KooglerApi(scope).use { it.listAgents() }
      } finally {
        scope.cancel()
      }
    }
  ) : SuspendingCliktCommand(name = "list-agents") {
    /** Help text describing this command for agents and users. */
    override fun help(context: Context): String =
      "List all agents defined in the agents directory. " +
        "Output includes each agent's name, model, and description. " +
        "Use the name shown here as the **--agentId** value for the **prompt** subcommand."

    /** Executes the command. */
    override suspend fun run() {
      val listing = executor()
      echo(formatListing(listing))
    }
  }

  /**
   * The command for creating a default Koogler configuration file.
   *
   * Writes a JSON file containing all config defaults to either the global config location
   * (`~/.config/koogler/koogler.json`) or the local project config location (`.koogler.json`) depending on whether
   * `--global` is supplied.
   *
   * @param executor a function that performs the write and returns an [InitResult]; override in tests to inject a
   *   result without hitting the filesystem
   */
  class Init(private val executor: (Boolean) -> InitResult = { global -> initKooglerConfig(global) }) :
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
}

private fun formatListing(listing: AgentListing): String = buildString {
  appendLine("**Agents directory:** ${listing.agentsDir}")
  if (listing.agents.isEmpty() && listing.errors.isEmpty()) {
    appendLine()
    append("*No agents defined.*")
  } else {
    for (agent in listing.agents) {
      appendLine()
      appendLine("## ${agent.name}")
      agent.description?.let { appendLine("- **Description:** $it") }
      appendLine("- **Model:** ${agent.model}")
    }
    for (error in listing.errors) {
      appendLine()
      appendLine("## ${error.name}")
      append("- **Error:** ${error.message}")
    }
  }
}

/**
 * Entry point for the Koogler application.
 *
 * @param args command-line arguments passed to the CLI
 */
@Suppress("RedundantSuspendModifier") // needed until we move to Detekt 2.0.0 or higher
suspend fun main(args: Array<String>) {
  val command = KooglerCommand()

  if (System.console() != null) {
    command.installMordantMarkdown()
  }

  command.subcommands(KooglerCommand.Prompt(), KooglerCommand.ListAgents(), KooglerCommand.Init()).main(args)
}
