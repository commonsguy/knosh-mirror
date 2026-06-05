package com.commonsware.knosh.agents

import ai.koog.agents.core.tools.Tool
import ai.koog.agents.core.tools.ToolRegistry
import com.commonsware.knosh.common.RuntimeContext
import com.commonsware.knosh.common.ToolPermission
import com.commonsware.knosh.tools.CreateDirectoryTool
import com.commonsware.knosh.tools.DeleteFileTool
import com.commonsware.knosh.tools.FileInfoTool
import com.commonsware.knosh.tools.GetWorkingDirectoryTool
import com.commonsware.knosh.tools.GlobTool
import com.commonsware.knosh.tools.GrepTool
import com.commonsware.knosh.tools.ListDirectoryTreeTool
import com.commonsware.knosh.tools.MoveContentTool
import com.commonsware.knosh.tools.TextEditTool
import com.commonsware.knosh.tools.TextReadTool
import com.commonsware.knosh.tools.TextWriteTool
import com.commonsware.knosh.tools.WebFetchTool
import io.ktor.client.HttpClient
import io.ktor.client.engine.cio.CIO
import io.ktor.client.plugins.HttpTimeout
import java.io.Closeable
import kotlinx.coroutines.CoroutineDispatcher

/**
 * Holds the Knosh tool instances and builds a [ToolRegistry] for a given [AgentConfig].
 *
 * Tool instances are created once and shared across [build] calls. Each [build] call wraps all tools in
 * [PermissionCheckDecorator] with the supplied [AgentConfig] so that both tool and path permissions can be enforced at
 * execution time.
 *
 * @param dispatcher the coroutine dispatcher used for tool I/O operations
 * @param context the runtime context
 */
internal class KnoshToolSet(dispatcher: CoroutineDispatcher, private val context: RuntimeContext) : Closeable {
  private val httpClient = HttpClient(CIO) { install(HttpTimeout) }

  private val tools: List<Tool<*, *>> =
    listOf(
      CreateDirectoryTool(dispatcher, context),
      DeleteFileTool(dispatcher, context),
      FileInfoTool(dispatcher, context),
      GetWorkingDirectoryTool(context),
      GlobTool(dispatcher, context),
      GrepTool(dispatcher, context),
      ListDirectoryTreeTool(dispatcher, context),
      MoveContentTool(dispatcher, context),
      TextEditTool(dispatcher, context),
      TextReadTool(dispatcher, context),
      TextWriteTool(dispatcher, context),
      WebFetchTool(httpClient),
    )

  /** The set of tool names registered by this tool set. */
  internal val knownToolNames: Set<String> = tools.map { it.name }.toSet()

  /**
   * Builds a [ToolRegistry] with all tools wrapped in [PermissionCheckDecorator] carrying [agentConfig].
   *
   * @param agentConfig the agent configuration for the current prompt
   * @param commandPermissions command-level tool permissions from a file-defined command; empty when absent
   * @param commandExternalDirectories command-level external directory rules from a file-defined command; empty when
   *   absent
   * @param logFullToolCalls when `true`, tool args and results are logged without redaction; when `false`, long content
   *   fields are redacted
   * @param allowedToolIds when `null`, all tools are included; when empty, no tools are included; when non-empty, only
   *   tools whose names appear in the list are included
   * @return a [ToolRegistry] ready for use in an [ai.koog.agents.core.agent.AIAgent]
   */
  internal fun build(
    agentConfig: AgentConfig,
    commandPermissions: Map<String, List<ToolPermission>> = emptyMap(),
    commandExternalDirectories: Map<String, Boolean> = emptyMap(),
    logFullToolCalls: Boolean = false,
    allowedToolIds: List<String>? = null,
  ): ToolRegistry = ToolRegistry {
    // Safe: PermissionCheckDecorator<Any, Any>.execute() delegates directly to the wrapped tool's
    // execute(), which was typed at construction time. The erasure is invisible at runtime.
    @Suppress("UNCHECKED_CAST")
    fun wrap(tool: Tool<*, *>): PermissionCheckDecorator<*, *> =
      PermissionCheckDecorator(
        tool as Tool<Any, Any>,
        agentConfig,
        commandPermissions,
        commandExternalDirectories,
        logFullToolCalls,
      )

    val effectiveTools = if (allowedToolIds == null) tools else tools.filter { it.name in allowedToolIds }

    for (tool in effectiveTools) {
      tool(wrap(tool))
    }
  }

  override fun close() {
    httpClient.close()
  }
}
