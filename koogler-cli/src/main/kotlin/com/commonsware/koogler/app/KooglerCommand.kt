package com.commonsware.koogler.app

import com.commonsware.koogler.api.KooglerApi
import com.github.ajalt.clikt.command.SuspendingCliktCommand
import com.github.ajalt.clikt.command.main
import com.github.ajalt.clikt.core.subcommands
import com.github.ajalt.clikt.parameters.options.option
import com.github.ajalt.clikt.parameters.options.required
import com.github.ajalt.clikt.parameters.options.versionOption
import com.github.ajalt.clikt.parameters.types.defaultStdin
import com.github.ajalt.clikt.parameters.types.inputStream
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel

/** The root CLI command for the Koogler application. */
class KooglerCommand : SuspendingCliktCommand(name = "koogler") {
  init {
    versionOption(KooglerCommand::class.java.getPackage()?.implementationVersion ?: "dev")
  }

  /** No-op; all behavior is delegated to subcommands. */
  override suspend fun run() = Unit

  /** The command for having agents execute prompts */
  class Agent(
    private val executor: suspend (String, String, CoroutineScope) -> String? = { prompt, agentId, scope ->
      KooglerApi(scope).use { api -> api.runPrompt(prompt, agentId) }
    }
  ) : SuspendingCliktCommand() {
    /** The ID of the agent to use. */
    val id by option().required()

    /** The prompt text, read from the `--prompt` option or stdin. */
    val prompt by option().inputStream().defaultStdin()

    /** Executes the command. */
    override suspend fun run() {
      val scope = CoroutineScope(SupervisorJob())

      try {
        val text = prompt.bufferedReader().use { it.readText() }.trim()
        echo(executor(text, id, scope))
      } finally {
        scope.cancel()
      }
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
  KooglerCommand().subcommands(KooglerCommand.Agent()).main(args)
}
