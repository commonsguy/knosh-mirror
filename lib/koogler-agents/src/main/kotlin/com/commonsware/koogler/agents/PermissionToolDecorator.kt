package com.commonsware.koogler.agents

import ai.koog.agents.core.tools.Tool
import ai.koog.agents.core.tools.fail
import com.commonsware.koogler.tools.HasFilesystemPaths

/**
 * A [Tool] decorator that carries an [AgentConfig] into the tool execution context.
 *
 * Wraps [wrapped] transparently, forwarding all [execute] calls unchanged. The [agentConfig] is available for
 * permission checks at execution time. This class lives in `koogler-agents` so that [AgentConfig] need not be
 * referenced by tools in `koogler-tools`.
 */
internal class PermissionToolDecorator<A, B>(private val wrapped: Tool<A, B>, internal val agentConfig: AgentConfig) :
  Tool<A, B>(argsType = wrapped.argsType, resultType = wrapped.resultType, descriptor = wrapped.descriptor) {
  /**
   * Checks filesystem path permissions and tool permission rules, then delegates execution to the wrapped tool.
   *
   * First, if [args] implements [HasFilesystemPaths], each path returned by [HasFilesystemPaths.getFilesystemPaths] is
   * checked against [agentConfig]'s external-directory rules via [isPathAllowed]. Second, [checkToolPermissions]
   * evaluates [agentConfig]'s per-tool permission rules for this tool. Either check may throw
   * [ai.koog.agents.core.tools.ToolException.ValidationFailure] via [fail].
   *
   * @param args the tool arguments supplied by the LLM
   * @return the result from the wrapped tool
   */
  override suspend fun execute(args: A): B {
    val paths = if (args is HasFilesystemPaths) args.getFilesystemPaths() else emptyList()

    for (path in paths) {
      if (!isPathAllowed(path, agentConfig.externalDirectories)) {
        fail("Path not permitted: $path")
      }
    }

    checkToolPermissions(name, paths, agentConfig.permissions)

    return wrapped.execute(args)
  }
}
