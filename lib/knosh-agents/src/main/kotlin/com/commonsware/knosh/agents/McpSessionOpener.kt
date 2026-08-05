package com.commonsware.knosh.agents

import ai.koog.agents.core.tools.Tool
import ai.koog.agents.core.tools.ToolRegistry
import ai.koog.agents.mcp.McpToolRegistryProvider
import ai.koog.agents.mcp.metadata.McpServerInfo
import io.modelcontextprotocol.kotlin.sdk.client.Client
import io.modelcontextprotocol.kotlin.sdk.client.StdioClientTransport
import io.modelcontextprotocol.kotlin.sdk.types.Implementation
import kotlinx.coroutines.withTimeout
import kotlinx.io.asSink
import kotlinx.io.asSource
import kotlinx.io.buffered

/** Startup timeout, in milliseconds, used when a server sets no [McpServerEntry.timeout]. */
internal const val DEFAULT_MCP_STARTUP_TIMEOUT_MS = 5000L

private const val MILLIS_PER_SECOND = 1000L
private const val MCP_CLIENT_NAME = "knosh"
private const val MCP_CLIENT_VERSION = "1.0"

/** Spawns the process for [entry]'s configured command, applying [McpServerEntry.environment]. */
internal typealias McpProcessLauncher = (entry: McpServerEntry) -> Process

/** Builds an MCP [Client] over [process]'s stdio streams and completes the handshake. */
internal typealias McpClientConnector = suspend (process: Process) -> Client

/** Fetches [entry]'s tools from a connected [client] as a Koog [ToolRegistry], with names unprefixed. */
internal typealias McpToolDiscoverer = suspend (client: Client, entry: McpServerEntry) -> ToolRegistry

/**
 * Opens one [McpSession] per [McpServerResolution] whose [McpServerResolution.effectiveEnabled] is `true`, spawning
 * each server's process and completing its MCP handshake under a per-server startup timeout.
 *
 * A server whose spawn, handshake, discovery, or startup exceeds its timeout is handled per [McpServerEntry.required]:
 * when `false`, the failure is reported as a warning on stderr and the server is skipped; when `true`, any sessions
 * already opened by this call are closed and [McpServerStartupException] is thrown naming the server and the cause.
 *
 * @param servers the resolved servers to consider, as returned by `AIAgentFactory.resolveMcpServers`
 * @param launcher spawns the process for a server; production default starts [McpServerEntry.command] with
 *   [McpServerEntry.environment] applied
 * @param connector builds and connects the MCP client over a spawned process's stdio; production default wraps the
 *   process's streams in a [StdioClientTransport] and performs the handshake
 * @param discoverer fetches a connected server's tools; production default delegates to
 *   [McpToolRegistryProvider.fromClient]
 * @param knownToolNames tool names already taken; forwarded to [McpSessions] to guard the merged registry against
 *   collisions
 * @return the [McpSessions] of every session successfully opened
 * @throws McpServerStartupException if a `required` server fails to start
 */
internal suspend fun openMcpSessions(
  servers: List<McpServerResolution>,
  launcher: McpProcessLauncher = ::launchMcpProcess,
  connector: McpClientConnector = ::connectMcpClient,
  discoverer: McpToolDiscoverer = ::discoverMcpTools,
  knownToolNames: Set<String> = emptySet(),
): McpSessions {
  val sessions = mutableListOf<McpSession>()

  for (resolution in servers) {
    if (!resolution.effectiveEnabled) continue

    val session =
      try {
        openOneSession(resolution.server, launcher, connector, discoverer)
      } catch (required: McpServerStartupException) {
        McpSessions(sessions).close()
        throw required
      }

    if (session != null) sessions.add(session)
  }

  return McpSessions(sessions, knownToolNames)
}

private suspend fun openOneSession(
  entry: McpServerEntry,
  launcher: McpProcessLauncher,
  connector: McpClientConnector,
  discoverer: McpToolDiscoverer,
): McpSession? {
  var process: Process? = null

  return try {
    withTimeout(effectiveStartupTimeoutMs(entry)) {
      val launched = launcher(entry)

      process = launched

      val client = connector(launched)
      val discovered = discoverer(client, entry)
      val toolRegistry = namespaceTools(discovered, entry.name)

      McpSession(entry.name, launched, client, toolRegistry)
    }
  } catch (expected: Exception) {
    process?.let { runCatching { terminateProcess(it) } }
    handleStartupFailure(entry, expected)
    null
  }
}

/** Wraps every tool in [discovered] with [McpToolNamespaceDecorator] so it advertises `"<serverHandle>_<name>"`. */
@Suppress("UNCHECKED_CAST")
private fun namespaceTools(discovered: ToolRegistry, serverHandle: String): ToolRegistry = ToolRegistry {
  tools(discovered.tools.map { McpToolNamespaceDecorator(it as Tool<Any?, Any?>, serverHandle) })
}

private suspend fun handleStartupFailure(entry: McpServerEntry, cause: Exception) {
  val message = "MCP server '${entry.name}' failed to start (${cause.message})."

  if (!entry.required) {
    System.err.println("Warning: $message Continuing without it.")
    return
  }

  throw McpServerStartupException(message, cause)
}

private fun effectiveStartupTimeoutMs(entry: McpServerEntry): Long =
  entry.timeout?.let { it * MILLIS_PER_SECOND } ?: DEFAULT_MCP_STARTUP_TIMEOUT_MS

private fun launchMcpProcess(entry: McpServerEntry): Process {
  val builder = ProcessBuilder(entry.command)

  builder.environment().putAll(entry.environment)

  return builder.start()
}

private suspend fun connectMcpClient(process: Process): Client {
  val transport =
    StdioClientTransport(
      input = process.inputStream.asSource().buffered(),
      output = process.outputStream.asSink().buffered(),
      error = process.errorStream.asSource().buffered(),
    )
  val client = Client(clientInfo = Implementation(name = MCP_CLIENT_NAME, version = MCP_CLIENT_VERSION))

  client.connect(transport)

  return client
}

private suspend fun discoverMcpTools(client: Client, entry: McpServerEntry): ToolRegistry =
  McpToolRegistryProvider.fromClient(
    mcpClient = client,
    serverInfo = McpServerInfo(command = entry.command.firstOrNull()),
  )
