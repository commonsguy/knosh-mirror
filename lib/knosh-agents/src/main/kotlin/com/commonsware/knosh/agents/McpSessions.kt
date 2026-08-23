package com.commonsware.knosh.agents

import ai.koog.agents.core.tools.ToolBase
import ai.koog.agents.core.tools.ToolRegistry

/**
 * The MCP sessions opened for a single CLI invocation, returned by [openMcpSessions]. The caller that opened these
 * sessions owns them and must [close] them when the invocation finishes.
 *
 * @property sessions the opened sessions, in server-name order
 * @param knownToolNames tool names already taken (typically Knosh's built-in tool names); any MCP tool colliding with
 *   one of these, or with a tool from an earlier session, is dropped from [toolRegistry] with a stderr warning
 */
public class McpSessions
internal constructor(internal val sessions: List<McpSession>, knownToolNames: Set<String> = emptySet()) {
  /** The number of sessions in this set. */
  public val size: Int
    get() = sessions.size

  /**
   * Whether every session in this set is still alive. For a local session this reflects the underlying process; for a
   * remote session there is no process or liveness probe to poll, so "alive" means "not yet closed" — a remote session
   * counts as alive until [close] runs.
   */
  public val allAlive: Boolean
    get() = sessions.all { it.isAlive }

  /**
   * The tools of every session in this set, merged into one registry. Computed once, here, rather than recomputed on
   * each access, so the duplicate-name check below runs exactly once per run.
   */
  public val toolRegistry: ToolRegistry = mergeToolRegistries(sessions, knownToolNames)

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

/**
 * Folds each session's [McpSession.toolRegistry] into one registry, in [sessions] order. A tool whose name is already
 * in [knownToolNames], or already taken by an earlier session in this fold, is dropped with a stderr warning naming the
 * tool and the server.
 */
private fun mergeToolRegistries(sessions: List<McpSession>, knownToolNames: Set<String>): ToolRegistry {
  val taken = knownToolNames.toMutableSet()
  val merged = mutableListOf<ToolBase<*, *>>()

  for (session in sessions) {
    for (tool in session.toolRegistry.tools) {
      if (tool.name in taken) {
        System.err.println(
          "Warning: MCP tool '${tool.name}' from server '${session.name}' collides with an existing tool name and " +
            "will not be offered."
        )
        continue
      }

      taken.add(tool.name)
      merged.add(tool)
    }
  }

  return ToolRegistry { tools(merged) }
}
