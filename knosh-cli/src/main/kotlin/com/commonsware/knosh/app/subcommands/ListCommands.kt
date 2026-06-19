package com.commonsware.knosh.app.subcommands

import com.commonsware.knosh.api.KnoshApi
import com.commonsware.knosh.commands.CommandListing
import com.github.ajalt.clikt.command.SuspendingCliktCommand
import com.github.ajalt.clikt.core.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel

internal class ListCommands(
  private val executor: suspend () -> CommandListing = {
    val scope = CoroutineScope(SupervisorJob())

    try {
      KnoshApi(scope).use { it.listCommandSpecs(reservedNames = emptySet()) }
    } finally {
      scope.cancel()
    }
  }
) : SuspendingCliktCommand(name = "list-commands") {
  override fun help(context: Context): String =
    "List all file-defined commands found in the configured commands directory."

  override suspend fun run() {
    val listing = executor()

    echo(formatListing(listing))
  }
}

private fun formatListing(listing: CommandListing): String = buildString {
  appendLine("Commands directory: ${listing.commandsDir}")
  appendLine()

  if (listing.commands.isEmpty()) {
    appendLine("No commands found.")
    return@buildString
  }

  listing.commands
    .sortedBy { it.name }
    .forEach { cmd ->
      appendLine("## ${cmd.name}")
      appendLine()
      appendLine("- agent: ${cmd.agentId ?: "(none — pass --agentId at invocation)"}")
      cmd.description?.let { appendLine("- description: $it") }
      appendLine()
    }
}
