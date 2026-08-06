package com.commonsware.knosh.agents

import io.modelcontextprotocol.kotlin.sdk.client.Client
import io.modelcontextprotocol.kotlin.sdk.client.StdioClientTransport
import io.modelcontextprotocol.kotlin.sdk.types.Implementation
import kotlinx.io.asSink
import kotlinx.io.asSource
import kotlinx.io.buffered

private const val MCP_CLIENT_NAME = "knosh"
private const val MCP_CLIENT_VERSION = "1.0"

/** Spawns the process for [entry]'s configured command, applying [LocalMcpServerEntry.environment]. */
internal typealias McpProcessLauncher = (entry: LocalMcpServerEntry) -> Process

/** Builds an MCP [Client] over [process]'s stdio streams and completes the handshake. */
internal typealias McpClientConnector = suspend (process: Process) -> Client

/**
 * Spawns [entry]'s process, completes the MCP handshake over its stdio streams via [connector], and discovers its tools
 * via [discoverer], namespaced per [namespaceTools]. If anything after the process is spawned fails, the process is
 * terminated before the failure propagates.
 *
 * @param entry the local server to open a session for
 * @param launcher spawns the process; production default starts [LocalMcpServerEntry.command] with
 *   [LocalMcpServerEntry.environment] applied
 * @param connector builds and connects the MCP client over the spawned process's stdio; production default wraps the
 *   process's streams in a [StdioClientTransport] and performs the handshake
 * @param discoverer fetches the connected server's tools
 * @return the opened [LocalMcpSession]
 */
internal suspend fun openLocalSession(
  entry: LocalMcpServerEntry,
  launcher: McpProcessLauncher,
  connector: McpClientConnector,
  discoverer: McpToolDiscoverer,
): McpSession {
  val process = launcher(entry)

  return try {
    val client = connector(process)
    val discovered = discoverer(client, entry)
    val toolRegistry = namespaceTools(discovered, entry.name)

    LocalMcpSession(entry.name, process, client, toolRegistry)
  } catch (expected: Exception) {
    runCatching { terminateProcess(process) }
    throw expected
  }
}

/** Spawns [entry]'s configured command, applying its environment. Production default for [McpProcessLauncher]. */
internal fun launchMcpProcess(entry: LocalMcpServerEntry): Process {
  val builder = ProcessBuilder(entry.command)

  builder.environment().putAll(entry.environment)

  return builder.start()
}

/**
 * Connects an MCP [Client] over [process]'s stdio via [StdioClientTransport]. Production default for
 * [McpClientConnector].
 */
internal suspend fun connectMcpClient(process: Process): Client {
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
