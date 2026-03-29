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
public class PermissionToolDecorator<A, B>(private val wrapped: Tool<A, B>, public val agentConfig: AgentConfig) :
  Tool<A, B>(argsType = wrapped.argsType, resultType = wrapped.resultType, descriptor = wrapped.descriptor) {
  /**
   * Checks filesystem path permissions then delegates execution to the wrapped tool.
   *
   * If [args] implements [HasFilesystemPaths], each path returned by [HasFilesystemPaths.getFilesystemPaths] is checked
   * against [agentConfig]'s external-directory rules. The first disallowed path causes [fail] to be called, which
   * throws [ai.koog.agents.core.tools.ToolException.ValidationFailure].
   *
   * @param args the tool arguments supplied by the LLM
   * @return the result from the wrapped tool
   */
  override suspend fun execute(args: A): B {
    if (args is HasFilesystemPaths) {
      for (path in args.getFilesystemPaths()) {
        if (!isPathAllowed(path, agentConfig.externalDirectories)) {
          fail("Path not permitted: $path")
        }
      }
    }

    return wrapped.execute(args)
  }
}
