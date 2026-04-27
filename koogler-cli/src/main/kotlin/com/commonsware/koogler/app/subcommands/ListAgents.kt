package com.commonsware.koogler.app.subcommands

import com.commonsware.koogler.api.AgentListing
import com.commonsware.koogler.api.KooglerApi
import com.github.ajalt.clikt.command.SuspendingCliktCommand
import com.github.ajalt.clikt.core.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel

/**
 * The command for listing all defined agents.
 *
 * Prints the agents directory path and, for each agent, its name, model, and (if present) description, formatted as
 * light Markdown.
 *
 * @param executor a suspending function that returns the [AgentListing]; override in tests to inject a pre-built
 *   listing without hitting the filesystem
 */
internal class ListAgents(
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
