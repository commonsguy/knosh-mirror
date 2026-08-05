package com.commonsware.knosh.agents

import ai.koog.agents.core.tools.ToolRegistry
import io.modelcontextprotocol.kotlin.sdk.client.Client
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Grace period, in milliseconds, allowed for a process to exit after [Process.destroy] before [Process.destroyForcibly]
 * is used.
 */
internal const val PROCESS_DESTROY_GRACE_PERIOD_MS = 2000L

private const val PROCESS_POLL_INTERVAL_MS = 50L

/**
 * One connected local MCP server, live for the duration of a single CLI invocation: its spawned process and the client
 * that completed the MCP handshake with it.
 *
 * @property name the in-Knosh server identifier this session was opened for
 * @property toolRegistry this server's tools, namespaced as `"<name>_<toolName>"`
 * @param process the spawned server process
 * @param client the MCP client connected to [process]
 * @param closeClient closes [client]; test seam, defaults to [Client.close]
 */
internal class McpSession(
  val name: String,
  private val process: Process,
  private val client: Client,
  val toolRegistry: ToolRegistry,
  private val closeClient: suspend (Client) -> Unit = { it.close() },
) {
  /** Whether the underlying process is still running. */
  val isAlive: Boolean
    get() = process.isAlive

  /**
   * Closes the MCP client connection, then terminates the underlying process. The client-close step is best-effort: a
   * failure closing [client] is logged and does not prevent the process termination ladder from running.
   */
  suspend fun close() {
    runCatching { closeClient(client) }
      .onFailure { System.err.println("Warning: MCP server '$name' client failed to close cleanly (${it.message}).") }

    terminateProcess(process)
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

  withTimeoutOrNull(PROCESS_DESTROY_GRACE_PERIOD_MS) { while (process.isAlive) delay(PROCESS_POLL_INTERVAL_MS) }

  if (process.isAlive) process.destroyForcibly()
}
