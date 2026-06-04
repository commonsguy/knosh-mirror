package com.commonsware.knosh.app.subcommands

import com.commonsware.knosh.api.AgentToolAccessLevel
import com.commonsware.knosh.api.KnoshApi
import com.commonsware.knosh.api.ToolAccessSummary
import com.commonsware.knosh.api.ToolListing
import com.commonsware.knosh.api.ToolSummary
import com.github.ajalt.clikt.command.SuspendingCliktCommand
import com.github.ajalt.clikt.core.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel

internal class ListTools(
  private val executor: suspend () -> ToolListing = {
    val scope = CoroutineScope(SupervisorJob())

    try {
      KnoshApi(scope).use { it.listTools() }
    } finally {
      scope.cancel()
    }
  }
) : SuspendingCliktCommand(name = "list-tools") {
  override fun help(context: Context): String =
    "List all tools registered in the application. " +
      "Output includes each tool's name, whether it performs write operations, and which agents have access. " +
      "Use the tool names shown here when configuring **permission** blocks in agent Markdown files."

  override suspend fun run() {
    val listing = executor()

    echo(formatListing(listing))
  }
}

private fun formatListing(listing: ToolListing): String = buildString {
  if (listing.tools.isEmpty()) {
    append("*No tools defined.*")
  } else {
    for (tool in listing.tools) {
      appendLine()
      appendLine("## ${tool.id}")
      appendLine("- **Write capable:** ${if (tool.isWriteCapable) "yes" else "no"}")
      appendLine(formatAccess(tool))
    }
  }
}

private fun formatAccess(tool: ToolSummary): String =
  when (val access = tool.access) {
    ToolAccessSummary.AllAgentsFullAccess -> "- **Agent access:** All agents can access this tool with no restrictions."

    ToolAccessSummary.NoAgentsAccess -> "- **Agent access:** No agents can access this tool."

    is ToolAccessSummary.Breakdown ->
      buildString {
          appendLine("- **Agent access:**")

          for (agentAccess in access.perAgent) {
            when (val level = agentAccess.access) {
              AgentToolAccessLevel.FullAccess -> appendLine("  - ${agentAccess.agentName}: allowed")
              AgentToolAccessLevel.NoAccess -> appendLine("  - ${agentAccess.agentName}: denied")
              is AgentToolAccessLevel.Restricted -> {
                appendLine("  - ${agentAccess.agentName}: restricted")
                for (rule in level.rules) {
                  appendLine("    - ${rule.pattern}: ${if (rule.isAllowed) "allow" else "deny"}")
                }
              }
            }
          }
        }
        .trimEnd()
  }
