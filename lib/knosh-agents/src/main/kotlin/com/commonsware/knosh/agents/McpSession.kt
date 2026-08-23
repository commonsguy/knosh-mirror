package com.commonsware.knosh.agents

import ai.koog.agents.core.tools.ToolRegistry
import io.ktor.client.HttpClient
import io.modelcontextprotocol.kotlin.sdk.client.Client
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Grace period, in milliseconds, allowed for a process to exit after [Process.destroy] before [Process.destroyForcibly]
 * is used.
 */
internal const val PROCESS_DESTROY_GRACE_PERIOD_MS = 2000L

private const val PROCESS_POLL_INTERVAL_MS = 50L

/**
 * One connected MCP server, live for the duration of a single CLI invocation: the client that completed the MCP
 * handshake with it, and the tools it contributed. A subtype holds the type-specific resource ([LocalMcpSession]'s
 * process, [RemoteMcpSession]'s [HttpClient]) and implements [releaseResources] to give it back.
 *
 * @property name the in-Knosh server identifier this session was opened for
 * @param client the MCP client connected to the server
 * @property toolRegistry this server's tools, namespaced as `"<name>_<toolName>"`
 * @param closeClient closes [client]; test seam. Every concrete subtype supplies its own default of [Client.close]
 *   since this base class is never instantiated directly.
 */
internal abstract class McpSession(
  val name: String,
  private val client: Client,
  val toolRegistry: ToolRegistry,
  private val closeClient: suspend (Client) -> Unit,
) {
  /** Whether this session's underlying resource (process or connection) is still alive. */
  abstract val isAlive: Boolean

  /**
   * Closes the MCP client connection, then releases the type-specific resource via [releaseResources]. The client-close
   * step is best-effort: a failure closing [client] is logged and does not prevent resource release.
   */
  suspend fun close() {
    runCatching { closeClient(client) }
      .onFailure { System.err.println("Warning: MCP server '$name' client failed to close cleanly (${it.message}).") }

    releaseResources()
  }

  /** Releases this session's type-specific resource (terminates the process / closes the [HttpClient]). */
  protected abstract suspend fun releaseResources()
}

/**
 * One connected local MCP server: its spawned process, plus the [McpSession] base.
 *
 * @param name the in-Knosh server identifier this session was opened for
 * @param process the spawned server process
 * @param client the MCP client connected to the server
 * @param toolRegistry this server's tools, namespaced as `"<name>_<toolName>"`
 * @param closeClient closes [client]; test seam
 */
internal class LocalMcpSession(
  name: String,
  private val process: Process,
  client: Client,
  toolRegistry: ToolRegistry,
  closeClient: suspend (Client) -> Unit = { it.close() },
) : McpSession(name, client, toolRegistry, closeClient) {
  override val isAlive: Boolean
    get() = process.isAlive

  override suspend fun releaseResources() {
    terminateProcess(process)
  }
}

/**
 * One connected remote MCP server: the [HttpClient] it was opened with, plus the [McpSession] base. One `HttpClient`
 * per remote server, created at open and closed at close — no shared client, so one server's teardown can never affect
 * another's.
 *
 * @param name the in-Knosh server identifier this session was opened for
 * @param httpClient the HTTP client used for this server's Streamable HTTP connection; closed by [releaseResources]
 * @param client the MCP client connected to the server
 * @param toolRegistry this server's tools, namespaced as `"<name>_<toolName>"`
 * @param closeClient closes [client]; test seam
 */
internal class RemoteMcpSession(
  name: String,
  private val httpClient: HttpClient,
  client: Client,
  toolRegistry: ToolRegistry,
  closeClient: suspend (Client) -> Unit = { it.close() },
) : McpSession(name, client, toolRegistry, closeClient) {
  private var alive = true

  /**
   * Whether this session has not yet been closed. There is no process to poll, and the MCP SDK exposes no liveness
   * probe for a Streamable HTTP connection, so this reports the session's own close state rather than the remote
   * server's.
   */
  override val isAlive: Boolean
    get() = alive

  override suspend fun releaseResources() {
    httpClient.close()
    alive = false
  }
}

/**
 * Terminates [process], escalating from [Process.destroy] to [Process.destroyForcibly] if the process has not exited
 * within [PROCESS_DESTROY_GRACE_PERIOD_MS].
 *
 * @param process the process to terminate
 */
internal suspend fun terminateProcess(process: Process) {
  if (!process.isAlive) return

  process.destroy()

  withTimeoutOrNull(PROCESS_DESTROY_GRACE_PERIOD_MS.milliseconds) {
    while (process.isAlive) delay(PROCESS_POLL_INTERVAL_MS.milliseconds)
  }

  if (process.isAlive) process.destroyForcibly()
}
