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
import com.commonsware.knosh.tools.LimitConfigurable
import com.commonsware.knosh.tools.ListDirectoryTreeTool
import com.commonsware.knosh.tools.MoveContentTool
import com.commonsware.knosh.tools.TextEditTool
import com.commonsware.knosh.tools.TextReadTool
import com.commonsware.knosh.tools.TextWriteTool
import com.commonsware.knosh.tools.ToolLimits
import com.commonsware.knosh.tools.WebFetchConfig
import com.commonsware.knosh.tools.WebFetchTool
import io.ktor.client.HttpClient
import io.ktor.client.engine.cio.CIO
import io.ktor.client.plugins.HttpTimeout
import java.io.Closeable
import kotlinx.coroutines.CoroutineDispatcher

/**
 * Holds the Knosh tool instances and builds a [ToolRegistry] for a given [AgentConfig].
 *
 * The eagerly-created tool instances back the set of tool names (which do not depend on limits). Each [build] call
 * wraps the tools in [PermissionCheckDecorator] with the supplied [AgentConfig], and substitutes freshly-constructed,
 * limit-configured instances for limit-sensitive tools (those implementing [LimitConfigurable]) using the supplied
 * [ToolLimits].
 *
 * @param dispatcher the coroutine dispatcher used for tool I/O operations
 * @param context the runtime context
 */
internal class KnoshToolSet(private val dispatcher: CoroutineDispatcher, private val context: RuntimeContext) :
  Closeable {
  private val httpClient =
    HttpClient(CIO) {
      install(HttpTimeout)
      followRedirects = false
    }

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
   * Builds a [ToolRegistry] with all tools wrapped in [PermissionCheckDecorator] carrying [agentConfig], applying
   * [toolLimits] to limit-sensitive tools (those implementing [LimitConfigurable]).
   *
   * @param agentConfig the agent configuration for the current prompt
   * @param commandPermissions command-level tool permissions from a file-defined command; empty when absent
   * @param commandExternalDirectories command-level external directory rules from a file-defined command; empty when
   *   absent
   * @param logFullToolCalls when `true`, tool args and results are logged without redaction; when `false`, long content
   *   fields are redacted
   * @param allowedToolIds when `null`, all tools are included; when empty, no tools are included; when non-empty, only
   *   tools whose names appear in the list are included
   * @param toolLimits the configurable response-size limits applied to limit-sensitive tools; defaults to [ToolLimits]
   *   defaults
   * @param webFetch the SSRF egress policy applied to the `web-fetch` tool; defaults to [WebFetchConfig] defaults
   * @return a [ToolRegistry] ready for use in an [ai.koog.agents.core.agent.AIAgent]
   */
  internal fun build(
    agentConfig: AgentConfig,
    commandPermissions: Map<String, List<ToolPermission>> = emptyMap(),
    commandExternalDirectories: Map<String, Boolean> = emptyMap(),
    logFullToolCalls: Boolean = false,
    allowedToolIds: List<String>? = null,
    toolLimits: ToolLimits = ToolLimits(),
    webFetch: WebFetchConfig = WebFetchConfig(),
  ): ToolRegistry = ToolRegistry {
    // Safe: PermissionCheckDecorator<Any, Any>.execute() delegates directly to the wrapped tool's
    // execute(), which was typed at construction time. The erasure is invisible at runtime.
    @Suppress("UNCHECKED_CAST")
    fun wrap(toolToWrap: Tool<*, *>): PermissionCheckDecorator<*, *> =
      PermissionCheckDecorator(
        toolToWrap as Tool<Any, Any>,
        agentConfig,
        commandPermissions,
        commandExternalDirectories,
        logFullToolCalls,
        context.workingDir,
        context.userHome,
      )

    val effectiveTools = if (allowedToolIds == null) tools else tools.filter { it.name in allowedToolIds }

    for (original in effectiveTools) {
      tool(wrap(withLimits(applyWebFetchConfig(original, webFetch), toolLimits)))
    }
  }

  /**
   * Returns a freshly-constructed, guard-configured [WebFetchTool] built from [webFetch] when [original] is the
   * `web-fetch` tool, or [original] unchanged for any other tool.
   *
   * @param original the tool from the eager [tools] list
   * @param webFetch the SSRF egress policy to apply when [original] is [WebFetchTool]
   * @return a guard-configured [WebFetchTool] replacement, or [original]
   */
  private fun applyWebFetchConfig(original: Tool<*, *>, webFetch: WebFetchConfig): Tool<*, *> =
    if (original is WebFetchTool) WebFetchTool.withConfig(httpClient, webFetch) else original

  /**
   * Returns a limit-configured replacement for tools that implement [LimitConfigurable], or [original] unchanged for
   * any other tool.
   *
   * Tools opt in to limit configuration by implementing [LimitConfigurable], which allows new limit-sensitive tools to
   * be added without modifying this central function.
   *
   * @param original the tool from the eager [tools] list
   * @param toolLimits the configurable response-size limits to apply
   * @return a freshly-constructed, limit-configured tool for limit-sensitive tools, or [original]
   */
  private fun withLimits(original: Tool<*, *>, toolLimits: ToolLimits): Tool<*, *> =
    (original as? LimitConfigurable)?.withLimits(toolLimits) ?: original

  override fun close() {
    httpClient.close()
  }
}
