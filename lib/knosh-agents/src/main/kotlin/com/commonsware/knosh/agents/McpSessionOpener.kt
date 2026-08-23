package com.commonsware.knosh.agents

import ai.koog.agents.core.tools.Tool
import ai.koog.agents.core.tools.ToolRegistry
import ai.koog.agents.mcp.McpToolRegistryProvider
import ai.koog.agents.mcp.metadata.McpServerInfo
import io.modelcontextprotocol.kotlin.sdk.client.Client
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.withTimeout

/** Startup timeout, in milliseconds, used when a server sets no [McpServerEntry.timeout]. */
internal const val DEFAULT_MCP_STARTUP_TIMEOUT_MS = 5000L

private const val MILLIS_PER_SECOND = 1000L

/** Fetches [entry]'s tools from a connected [client] as a Koog [ToolRegistry], with names unprefixed. */
internal typealias McpToolDiscoverer = suspend (client: Client, entry: McpServerEntry) -> ToolRegistry

/**
 * Opens one [McpSession] per [McpServerResolution] whose [McpServerResolution.effectiveEnabled] is `true` — spawning a
 * local server's process, or connecting a remote server over Streamable HTTP with its resolved headers — and completing
 * its MCP handshake under a per-server startup timeout.
 *
 * A server whose spawn/connect, handshake, discovery, or startup exceeds its timeout is handled per
 * [McpServerEntry.required]: when `false`, the failure is reported as a warning on stderr and the server is skipped;
 * when `true`, any sessions already opened by this call are closed and [McpServerStartupException] is thrown naming the
 * server and the cause.
 *
 * @param servers the resolved servers to consider, as returned by `AIAgentFactory.resolveMcpServers`
 * @param launcher spawns the process for a local server; production default starts [LocalMcpServerEntry.command] with
 *   [LocalMcpServerEntry.environment] applied
 * @param connector builds and connects the MCP client over a spawned local process's stdio; production default wraps
 *   the process's streams in a `StdioClientTransport` and performs the handshake
 * @param remoteConnector connects the MCP client to a remote server over Streamable HTTP; production default is
 *   [connectRemoteMcpClient]
 * @param discoverer fetches a connected server's tools; production default delegates to
 *   [McpToolRegistryProvider.fromClient]
 * @param envLookup reads an environment variable by name, used to resolve `{env:VAR}` remote header values; defaults to
 *   [System.getenv]
 * @param knownToolNames tool names already taken; forwarded to [McpSessions] to guard the merged registry against
 *   collisions
 * @return the [McpSessions] of every session successfully opened
 * @throws McpServerStartupException if a `required` server fails to start
 */
internal suspend fun openMcpSessions(
  servers: List<McpServerResolution>,
  launcher: McpProcessLauncher = ::launchMcpProcess,
  connector: McpClientConnector = ::connectMcpClient,
  remoteConnector: McpRemoteConnector = ::connectRemoteMcpClient,
  discoverer: McpToolDiscoverer = ::discoverMcpTools,
  envLookup: (String) -> String? = System::getenv,
  knownToolNames: Set<String> = emptySet(),
): McpSessions {
  val sessions = mutableListOf<McpSession>()

  for (resolution in servers) {
    if (!resolution.effectiveEnabled) continue

    val session =
      try {
        openOneSession(resolution.server, launcher, connector, remoteConnector, discoverer, envLookup)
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
  remoteConnector: McpRemoteConnector,
  discoverer: McpToolDiscoverer,
  envLookup: (String) -> String?,
): McpSession? =
  try {
    openSingleMcpSession(entry, launcher, connector, remoteConnector, discoverer, envLookup)
  } catch (expected: Exception) {
    handleStartupFailure(entry, expected)
    null
  }

/**
 * Opens one [McpSession] for [entry] — spawning a local server's process, or connecting a remote server over Streamable
 * HTTP with its resolved headers — and completing its MCP handshake under a startup timeout.
 *
 * Unlike [openMcpSessions], this throws on any failure: it swallows nothing and warns about nothing. Callers decide
 * what a failure means — the run path's [openOneSession] reports it per [McpServerEntry.required], while a probe can
 * report it directly.
 *
 * @param entry the server to open a session for
 * @param launcher spawns the process for a local server
 * @param connector builds and connects the MCP client over a spawned local process's stdio
 * @param remoteConnector connects the MCP client to a remote server over Streamable HTTP
 * @param discoverer fetches a connected server's tools
 * @param envLookup reads an environment variable by name, used to resolve `{env:VAR}` remote header values
 * @param timeoutOverrideSeconds when non-null, replaces [entry]'s own timeout budget
 * @return the opened [McpSession]
 * @throws Exception if spawning, connecting, the handshake, or discovery fails or exceeds the timeout budget
 */
internal suspend fun openSingleMcpSession(
  entry: McpServerEntry,
  launcher: McpProcessLauncher,
  connector: McpClientConnector,
  remoteConnector: McpRemoteConnector,
  discoverer: McpToolDiscoverer,
  envLookup: (String) -> String?,
  timeoutOverrideSeconds: Int? = null,
): McpSession {
  val timeoutMs = timeoutOverrideSeconds?.let { it * MILLIS_PER_SECOND } ?: effectiveStartupTimeoutMs(entry)

  return withTimeout(timeoutMs.milliseconds) {
    when (entry) {
      is LocalMcpServerEntry -> openLocalSession(entry, launcher, connector, discoverer)
      is RemoteMcpServerEntry -> openRemoteSession(entry, envLookup, remoteConnector, discoverer)
    }
  }
}

/** Wraps every tool in [discovered] with [McpToolNamespaceDecorator] so it advertises `"<serverHandle>_<name>"`. */
@Suppress("UNCHECKED_CAST")
internal fun namespaceTools(discovered: ToolRegistry, serverHandle: String): ToolRegistry = ToolRegistry {
  tools(discovered.tools.map { McpToolNamespaceDecorator(it as Tool<Any?, Any?>, serverHandle) })
}

private fun handleStartupFailure(entry: McpServerEntry, cause: Exception) {
  val message = "MCP server '${entry.name}' failed to start (${cause.message})."

  if (!entry.required) {
    System.err.println("Warning: $message Continuing without it.")
    return
  }

  throw McpServerStartupException(message, cause)
}

private fun effectiveStartupTimeoutMs(entry: McpServerEntry): Long =
  entry.timeout?.let { it * MILLIS_PER_SECOND } ?: DEFAULT_MCP_STARTUP_TIMEOUT_MS

/** Fetches [entry]'s tools from [client]. Production default for [McpToolDiscoverer], shared by local and remote. */
internal suspend fun discoverMcpTools(client: Client, entry: McpServerEntry): ToolRegistry =
  McpToolRegistryProvider.fromClient(
    mcpClient = client,
    serverInfo =
      McpServerInfo(
        url = (entry as? RemoteMcpServerEntry)?.url,
        command = (entry as? LocalMcpServerEntry)?.command?.firstOrNull(),
      ),
  )
