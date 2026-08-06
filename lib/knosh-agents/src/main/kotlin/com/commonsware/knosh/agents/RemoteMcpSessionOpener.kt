package com.commonsware.knosh.agents

import io.ktor.client.HttpClient
import io.ktor.client.engine.cio.CIO
import io.ktor.client.plugins.sse.SSE
import io.modelcontextprotocol.kotlin.sdk.client.Client
import io.modelcontextprotocol.kotlin.sdk.client.mcpStreamableHttpTransport
import io.modelcontextprotocol.kotlin.sdk.types.Implementation

private const val MCP_CLIENT_NAME = "knosh"
private const val MCP_CLIENT_VERSION = "1.0"

/**
 * Connects an MCP [Client] to [entry] over Streamable HTTP, applying [headers] to the transport's requests. Returns the
 * [HttpClient] alongside the connected [Client] so the caller can close it later.
 */
internal typealias McpRemoteConnector =
  suspend (entry: RemoteMcpServerEntry, headers: Map<String, String>) -> Pair<HttpClient, Client>

/**
 * Resolves [entry]'s headers against [envLookup], connects to it over Streamable HTTP via [connector], and discovers
 * its tools via [discoverer], namespaced per [namespaceTools].
 *
 * Headers are resolved before [connector] runs, so an unset `{env:VAR}` (per [resolveMcpHeaders]) fails with no
 * `HttpClient` yet created and nothing to clean up. If anything after the `HttpClient` is created fails, that client is
 * closed before the failure propagates.
 *
 * @param entry the remote server to open a session for
 * @param envLookup reads an environment variable by name, forwarded to [resolveMcpHeaders]
 * @param connector resolves the connection; production default is [connectRemoteMcpClient]
 * @param discoverer fetches the connected server's tools
 * @return the opened [RemoteMcpSession]
 */
internal suspend fun openRemoteSession(
  entry: RemoteMcpServerEntry,
  envLookup: (String) -> String?,
  connector: McpRemoteConnector,
  discoverer: McpToolDiscoverer,
): McpSession {
  val headers = resolveMcpHeaders(entry.headers, envLookup)
  val (httpClient, client) = connector(entry, headers)

  return try {
    val discovered = discoverer(client, entry)
    val toolRegistry = namespaceTools(discovered, entry.name)

    RemoteMcpSession(entry.name, httpClient, client, toolRegistry)
  } catch (expected: Exception) {
    httpClient.close()
    throw expected
  }
}

/**
 * Creates a CIO-backed [HttpClient] with the Streamable HTTP transport's required `SSE` plugin, connects to [entry]'s
 * `url` with [headers] applied to every request, and completes the MCP handshake. Production default for
 * [McpRemoteConnector]. If the transport connect / handshake fails, the created `HttpClient` is closed before the
 * failure propagates.
 */
internal suspend fun connectRemoteMcpClient(
  entry: RemoteMcpServerEntry,
  headers: Map<String, String>,
): Pair<HttpClient, Client> {
  val httpClient = HttpClient(CIO) { install(SSE) }

  return try {
    val transport =
      httpClient.mcpStreamableHttpTransport(entry.url) {
        headers.forEach { (name, value) -> this.headers.append(name, value) }
      }
    val client = Client(clientInfo = Implementation(name = MCP_CLIENT_NAME, version = MCP_CLIENT_VERSION))

    client.connect(transport)

    Pair(httpClient, client)
  } catch (expected: Exception) {
    httpClient.close()
    throw expected
  }
}
