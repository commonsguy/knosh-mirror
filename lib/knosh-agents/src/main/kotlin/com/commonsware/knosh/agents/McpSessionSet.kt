package com.commonsware.knosh.agents

/**
 * The MCP sessions opened for a single CLI invocation, returned by [openMcpSessions]. The caller that opened this set
 * owns it and must [close] it when the invocation finishes.
 */
public class McpSessionSet internal constructor(internal val sessions: List<McpSession>) {
  /** The number of sessions in this set. */
  public val size: Int
    get() = sessions.size

  /** Whether every session in this set is still alive. */
  public val allAlive: Boolean
    get() = sessions.all { it.isAlive }

  /**
   * Closes every session in this set. Never throws: a failure closing one session is logged and does not prevent the
   * remaining sessions from closing.
   */
  public suspend fun close() {
    for (session in sessions) {
      try {
        session.close()
      } catch (expected: Exception) {
        System.err.println("Warning: MCP server '${session.name}' failed to close cleanly (${expected.message}).")
      }
    }
  }
}
