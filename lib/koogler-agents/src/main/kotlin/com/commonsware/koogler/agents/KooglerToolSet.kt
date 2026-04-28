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

/**
 * Holds the Koogler tool instances and builds a [ToolRegistry] for a given [AgentConfig].
 *
 * Tool instances are created once and shared across [build] calls. Each [build] call wraps all tools in
 * [AgentToolDecorator] with the supplied [AgentConfig] so that both tool and path permissions can be enforced at
 * execution time.
 *
 * @param dispatcher the coroutine dispatcher used for tool I/O operations
 */
internal class KooglerToolSet(dispatcher: CoroutineDispatcher) : Closeable {
  private val httpClient = HttpClient(CIO) { install(HttpTimeout) }

  private val tools: List<Tool<*, *>> =
    listOf(
      CreateDirectoryTool(dispatcher),
      DeleteFileTool(dispatcher),
      FileInfoTool(dispatcher),
      GetWorkingDirectoryTool(),
      GlobTool(dispatcher),
      GrepTool(dispatcher),
      ListDirectoryTreeTool(dispatcher),
      MoveContentTool(dispatcher),
      TextEditTool(dispatcher),
      TextReadTool(dispatcher),
      TextWriteTool(dispatcher),
      WebFetchTool(httpClient),
    )

  /** The set of tool names registered by this tool set. */
  internal val knownToolNames: Set<String> = tools.map { it.name }.toSet()

  /**
   * Builds a [ToolRegistry] with all tools wrapped in [AgentToolDecorator] carrying [agentConfig].
   *
   * @param agentConfig the agent configuration for the current prompt
   * @param logFullToolCalls when `true`, tool args and results are logged without redaction; when `false`, long content
   *   fields are redacted
   * @param allowedToolIds when `null`, all tools are included; when empty, no tools are included; when non-empty, only
   *   tools whose names appear in the list are included
   * @return a [ToolRegistry] ready for use in an [ai.koog.agents.core.agent.AIAgent]
   */
  internal fun build(
    agentConfig: AgentConfig,
    logFullToolCalls: Boolean = false,
    allowedToolIds: List<String>? = null,
  ): ToolRegistry = ToolRegistry {
    // Safe: AgentToolDecorator<Any, Any>.execute() delegates directly to the wrapped tool's
    // execute(), which was typed at construction time. The erasure is invisible at runtime.
    @Suppress("UNCHECKED_CAST")
    fun wrap(tool: Tool<*, *>): AgentToolDecorator<*, *> =
      AgentToolDecorator(tool as Tool<Any, Any>, agentConfig, logFullToolCalls)

    val effectiveTools = if (allowedToolIds == null) tools else tools.filter { it.name in allowedToolIds }

    for (tool in effectiveTools) {
      tool(wrap(tool))
    }
  }

  override fun close() {
    httpClient.close()
  }
}
