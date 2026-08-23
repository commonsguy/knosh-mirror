package com.commonsware.knosh.app.subcommands

import com.commonsware.knosh.agents.McpProbedParameter
import com.commonsware.knosh.agents.McpProbedTool
import com.commonsware.knosh.api.KnoshApi
import com.commonsware.knosh.api.McpProbe
import com.commonsware.knosh.api.McpServerSummary
import com.github.ajalt.clikt.command.SuspendingCliktCommand
import com.github.ajalt.clikt.core.Context
import com.github.ajalt.clikt.core.PrintMessage
import com.github.ajalt.clikt.parameters.arguments.argument
import com.github.ajalt.clikt.parameters.options.check
import com.github.ajalt.clikt.parameters.options.flag
import com.github.ajalt.clikt.parameters.options.option
import com.github.ajalt.clikt.parameters.types.int
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel

/**
 * The command for inspecting one configured MCP server: prints its `list-mcp` details, then connects to confirm it is
 * reachable and lists the tools it exposes.
 *
 * A disabled server is refused unless **--force** is supplied. Never executes a discovered tool — it connects,
 * discovers, and disconnects. Prints the server block, then exits nonzero for every outcome other than a successful
 * connection: an unknown server handle, a refused (disabled) server, or an unreachable server.
 *
 * @param executor a suspending function that receives the server name, the requested agent id (nullable), whether
 *   `--force` was supplied, and an optional timeout override in seconds, returning the [McpProbe] outcome; override in
 *   tests to inject a result without hitting the filesystem or a real MCP server
 */
internal class McpInfo(
  private val executor: suspend (String, String?, Boolean, Int?) -> McpProbe =
    { name, agentId, force, timeoutOverrideSeconds ->
      val scope = CoroutineScope(SupervisorJob())
      try {
        KnoshApi(scope).use { it.probeMcpServer(name, agentId, force, timeoutOverrideSeconds) }
      } finally {
        scope.cancel()
      }
    }
) : SuspendingCliktCommand(name = "mcp-info") {
  /** Help text describing this command for agents and users. */
  override fun help(context: Context): String =
    "Print one configured MCP server's list-mcp details, then connect to confirm it is reachable and list the " +
      "tools it exposes. Never executes a discovered tool. Use **--force** to probe a server that is effectively " +
      "disabled; use **--agent** to resolve per-agent mcp: overrides, same as list-mcp."

  /** The MCP server's name to probe. */
  val name: String by argument("NAME", help = "The MCP server's name to probe.")

  /** The agent id to resolve per-agent `mcp:` overrides for; `null` uses the configured default agent. */
  val agentId: String? by option("--agent", help = "Resolve per-agent mcp: overrides for this agent id.")

  /** Whether to probe the server even if it is effectively disabled. */
  val force: Boolean by
    option("--force", help = "Probe the server even if it is effectively disabled.").flag(default = false)

  /** Overrides the server's own startup timeout budget, in seconds. */
  val timeoutSeconds: Int? by
    option("--timeoutSeconds", "--timeout-seconds", help = "Override the server's startup timeout budget, in seconds.")
      .int()
      .check("--timeoutSeconds must be a positive integer") { it > 0 }

  /** Whether to also print each tool's required and optional parameters. */
  val verbose: Boolean by
    option("--verbose", help = "Also print each tool's required and optional parameters.").flag(default = false)

  /** Executes the command. */
  override suspend fun run() {
    when (val probe = executor(name, agentId, force, timeoutSeconds)) {
      is McpProbe.UnknownServer -> {
        throw PrintMessage(
          "Unknown MCP server '${probe.name}'. Known servers: ${probe.knownNames.joinToString(", ")}",
          statusCode = 1,
          printError = true,
        )
      }
      is McpProbe.Refused -> {
        echo(formatServerBlock(probe.server, probe.agentId))
        val agentSuffix = probe.agentId?.let { " for agent '$it'" } ?: ""
        throw PrintMessage(
          "Server '${probe.server.name}' is disabled$agentSuffix. Use --force to probe it anyway.",
          statusCode = 1,
          printError = true,
        )
      }
      is McpProbe.Unreachable -> {
        echo(formatServerBlock(probe.server, probe.agentId))
        throw PrintMessage(
          "Server '${probe.server.name}' is unreachable: ${probe.message}",
          statusCode = 1,
          printError = true,
        )
      }
      is McpProbe.Reachable -> {
        echo(formatServerBlock(probe.server, probe.agentId))
        echo(formatTools(probe.tools, verbose))
      }
    }
  }
}

private fun formatServerBlock(server: McpServerSummary, agentId: String?): String = buildString {
  appendLine("## ${server.name}${if (!server.enabled) " (disabled)" else ""}")
  appendLine()
  appendServerDetails(server)
  appendLine("- type: ${server.type}")
  server.timeout?.let { appendLine("- timeout: ${it}s") }
  appendStatus(server, agentId)
}

private fun formatTools(tools: List<McpProbedTool>, verbose: Boolean): String = buildString {
  appendLine("## Tools (${tools.size})")
  appendLine()

  if (tools.isEmpty()) {
    append("No tools exposed.")
    return@buildString
  }

  tools.forEach { tool ->
    appendLine("### ${tool.namespacedName}")
    appendLine()
    appendLine("- raw name: ${tool.rawName}")
    appendLine("- description: ${tool.description}")

    if (verbose) {
      appendParameters("required parameters", tool.requiredParameters)
      appendParameters("optional parameters", tool.optionalParameters)
    }

    appendLine()
  }
}

private fun StringBuilder.appendParameters(label: String, parameters: List<McpProbedParameter>) {
  if (parameters.isEmpty()) return

  appendLine("- $label")
  parameters.forEach { appendLine("    - ${it.name} (${it.type}): ${it.description}") }
}
