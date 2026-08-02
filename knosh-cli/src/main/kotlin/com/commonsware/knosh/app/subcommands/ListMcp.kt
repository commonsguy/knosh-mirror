package com.commonsware.knosh.app.subcommands

import com.commonsware.knosh.api.KnoshApi
import com.commonsware.knosh.api.McpListing
import com.github.ajalt.clikt.command.SuspendingCliktCommand
import com.github.ajalt.clikt.core.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel

/**
 * The command for listing all configured MCP servers.
 *
 * Prints each server's name, command, type, environment-variable count, and (if set) timeout, formatted as light
 * Markdown. Disabled servers are listed and annotated, not hidden.
 *
 * @param executor a suspending function that returns the [McpListing]; override in tests to inject a pre-built listing
 *   without hitting the filesystem
 */
internal class ListMcp(
  private val executor: suspend () -> McpListing = {
    val scope = CoroutineScope(SupervisorJob())
    try {
      KnoshApi(scope).use { it.listMcpServers() }
    } finally {
      scope.cancel()
    }
  }
) : SuspendingCliktCommand(name = "list-mcp") {
  /** Help text describing this command for agents and users. */
  override fun help(context: Context): String =
    "List all MCP servers configured under **mcp** in knosh.json. " +
      "Output includes each server's command, type, environment-variable count, and timeout (if set)."

  /** Executes the command. */
  override suspend fun run() {
    val listing = executor()

    echo(formatListing(listing))
  }
}

private fun formatListing(listing: McpListing): String = buildString {
  if (listing.servers.isEmpty()) {
    append("No MCP servers configured.")
    return@buildString
  }

  listing.servers
    .sortedBy { it.name }
    .forEach { server ->
      appendLine("## ${server.name}${if (!server.enabled) " (disabled)" else ""}")
      appendLine()
      appendLine("- command: ${server.command.joinToString(" ")}")
      appendLine("- type: ${server.type}")
      appendLine("- environment: ${server.environmentCount} variable(s)")
      server.timeout?.let { appendLine("- timeout: ${it}s") }
      appendLine()
    }
}
