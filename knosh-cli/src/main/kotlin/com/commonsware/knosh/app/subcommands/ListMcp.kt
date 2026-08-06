package com.commonsware.knosh.app.subcommands

import com.commonsware.knosh.api.KnoshApi
import com.commonsware.knosh.api.McpListing
import com.commonsware.knosh.api.McpServerSummary
import com.github.ajalt.clikt.command.SuspendingCliktCommand
import com.github.ajalt.clikt.core.Context
import com.github.ajalt.clikt.parameters.options.option
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel

/**
 * The command for listing all configured MCP servers.
 *
 * Prints each server's name, type, and (if set) timeout, formatted as light Markdown, plus type-specific details: a
 * local server's command and environment-variable count, or a remote server's URL and header count. Header and
 * environment-variable names and values are never printed. Disabled servers are listed and annotated, not hidden. When
 * an agent context is resolved (explicit **--agent**, or the configured default agent), also shows that agent's
 * effective enabled state and whether a per-agent `mcp:` override applied.
 *
 * @param executor a suspending function that receives the requested agent id (nullable) and returns the [McpListing];
 *   override in tests to inject a pre-built listing without hitting the filesystem
 */
internal class ListMcp(
  private val executor: suspend (String?) -> McpListing = { agentId ->
    val scope = CoroutineScope(SupervisorJob())
    try {
      KnoshApi(scope).use { it.listMcpServers(agentId) }
    } finally {
      scope.cancel()
    }
  }
) : SuspendingCliktCommand(name = "list-mcp") {
  /** Help text describing this command for agents and users. */
  override fun help(context: Context): String =
    "List all MCP servers configured under **mcp** in knosh.json. " +
      "Output includes each server's type and timeout (if set), plus a local server's command and " +
      "environment-variable count or a remote server's URL and header count. " +
      "Use **--agent** to also show effective per-agent status; defaults to the configured default agent."

  /** The agent id to resolve per-agent `mcp:` overrides for; `null` uses the configured default agent. */
  val agentId: String? by option("--agent", help = "Resolve per-agent mcp: overrides for this agent id.")

  /** Executes the command. */
  override suspend fun run() {
    val listing = executor(agentId)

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
      appendServerDetails(server)
      appendLine("- type: ${server.type}")
      server.timeout?.let { appendLine("- timeout: ${it}s") }
      appendStatus(server, listing.agentId)
      appendLine()
    }
}

private fun StringBuilder.appendServerDetails(server: McpServerSummary) {
  if (server.url != null) {
    appendLine("- url: ${server.url}")
    appendLine("- headers: ${server.headerCount} header(s)")
    return
  }

  appendLine("- command: ${server.command.joinToString(" ")}")
  appendLine("- environment: ${server.environmentCount} variable(s)")
}

private fun StringBuilder.appendStatus(server: McpServerSummary, agentId: String?) {
  if (agentId == null) return

  appendLine("- status")
  appendLine("    - global: ${if (server.enabled) "enabled" else "disabled"}")
  val overrideSuffix = if (server.overridden) " (override)" else " (inherited)"
  appendLine("    - agent '$agentId': ${if (server.effectiveEnabled) "enabled" else "disabled"}$overrideSuffix")
}
