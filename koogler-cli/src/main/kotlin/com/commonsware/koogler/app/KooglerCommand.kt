package com.commonsware.koogler.app

import com.commonsware.koogler.api.runPrompt
import com.github.ajalt.clikt.command.SuspendingCliktCommand
import com.github.ajalt.clikt.command.main
import com.github.ajalt.clikt.parameters.options.option
import com.github.ajalt.clikt.parameters.options.prompt

/** The root CLI command for the Koogler application. */
class KooglerCommand : SuspendingCliktCommand() {
  val prompt by option().prompt()

  /** Executes the command. */
  override suspend fun run() {
    echo(runPrompt(prompt))
  }
}

/**
 * Entry point for the Koogler application.
 *
 * @param args command-line arguments passed to the CLI
 */
@Suppress("RedundantSuspendModifier")
suspend fun main(args: Array<String>) {
  KooglerCommand().main(args)
}
