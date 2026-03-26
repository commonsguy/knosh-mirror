package com.commonsware.koogler.app

import com.commonsware.koogler.api.KooglerApi
import com.github.ajalt.clikt.command.SuspendingCliktCommand
import com.github.ajalt.clikt.command.main
import com.github.ajalt.clikt.core.subcommands
import com.github.ajalt.clikt.parameters.options.option
import com.github.ajalt.clikt.parameters.types.defaultStdin
import com.github.ajalt.clikt.parameters.types.inputStream

/** The root CLI command for the Koogler application. */
class KooglerCommand : SuspendingCliktCommand(name = "koogler") {
  /** No-op; all behavior is delegated to subcommands. */
  override suspend fun run() = Unit

  /** The command for having agents execute prompts */
  class Agent(
    private val executor: suspend (String) -> String? = { prompt ->
      val api = KooglerApi()
      try {
        api.runPrompt(prompt)
      } finally {
        api.close()
      }
    }
  ) : SuspendingCliktCommand() {
    /** The prompt text, read from the `--prompt` option or stdin. */
    val prompt by option().inputStream().defaultStdin()

    /** Executes the command. */
    override suspend fun run() {
      val text = prompt.bufferedReader().use { it.readText() }.trim()

      echo(executor(text))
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
