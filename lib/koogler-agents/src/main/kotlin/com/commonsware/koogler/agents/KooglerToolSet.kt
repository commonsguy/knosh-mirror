package com.commonsware.koogler.agents

import ai.koog.agents.core.tools.Tool
import ai.koog.agents.core.tools.ToolRegistry
import com.commonsware.koogler.tools.CreateDirectoryTool
import com.commonsware.koogler.tools.DeleteFileTool
import com.commonsware.koogler.tools.FileInfoTool
import com.commonsware.koogler.tools.GetWorkingDirectoryTool
import com.commonsware.koogler.tools.GlobTool
import com.commonsware.koogler.tools.GrepTool
import com.commonsware.koogler.tools.ListDirectoryTreeTool
import com.commonsware.koogler.tools.MoveContentTool
import com.commonsware.koogler.tools.TextEditTool
import com.commonsware.koogler.tools.TextReadTool
import com.commonsware.koogler.tools.TextWriteTool
import com.commonsware.koogler.tools.WebFetchTool
import io.ktor.client.HttpClient
import io.ktor.client.engine.cio.CIO
import io.ktor.client.plugins.HttpTimeout
import java.io.Closeable
import kotlinx.coroutines.CoroutineDispatcher

// Safe: PermissionToolDecorator<Any, Any>.execute() delegates directly to the wrapped tool's
// execute(), which was typed at construction time. The erasure is invisible at runtime.
@Suppress("UNCHECKED_CAST")
private fun wrap(tool: Tool<*, *>, agentConfig: AgentConfig): PermissionToolDecorator<*, *> =
  PermissionToolDecorator(tool as Tool<Any, Any>, agentConfig)

/**
 * Holds the Koogler tool instances and builds a [ToolRegistry] for a given [AgentConfig].
 *
 * Tool instances are created once and shared across [build] calls. Each [build] call wraps path-receiving tools in
 * [PermissionToolDecorator] with the supplied [AgentConfig]. [GetWorkingDirectoryTool] and [WebFetchTool] are
 * registered unwrapped.
 *
 * @param dispatcher the coroutine dispatcher used for tool I/O operations
 */
public class KooglerToolSet(dispatcher: CoroutineDispatcher) : Closeable {
  private val httpClient = HttpClient(CIO) { install(HttpTimeout) }

  // Tools that receive filesystem paths and must be wrapped with AgentConfig.
  private val wrappedTools: List<Tool<*, *>> =
    listOf(
      CreateDirectoryTool(dispatcher),
      DeleteFileTool(dispatcher),
      FileInfoTool(dispatcher),
      GlobTool(dispatcher),
      GrepTool(dispatcher),
      ListDirectoryTreeTool(dispatcher),
      MoveContentTool(dispatcher),
      TextEditTool(dispatcher),
      TextReadTool(dispatcher),
      TextWriteTool(dispatcher),
    )

  // Tools that do not receive filesystem paths and are registered without wrapping.
  private val unwrappedTools: List<Tool<*, *>> = listOf(GetWorkingDirectoryTool(), WebFetchTool(httpClient))

  /** The set of tool names registered by this tool set. */
  public val knownToolNames: Set<String> = (wrappedTools + unwrappedTools).map { it.name }.toSet()

  /**
   * Builds a [ToolRegistry] with all tools registered. Path-receiving tools are wrapped in [PermissionToolDecorator]
   * carrying [agentConfig].
   *
   * @param agentConfig the agent configuration for the current prompt
   * @return a [ToolRegistry] ready for use in an [ai.koog.agents.core.agent.AIAgent]
   */
  public fun build(agentConfig: AgentConfig): ToolRegistry = ToolRegistry {
    for (tool in wrappedTools) {
      tool(wrap(tool, agentConfig))
    }

    for (tool in unwrappedTools) {
      tool(tool)
    }
  }

  override fun close() {
    httpClient.close()
  }
}
