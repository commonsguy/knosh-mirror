package com.commonsware.koogler.agents

import ai.koog.agents.core.tools.Tool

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
   * Delegates execution to the wrapped tool without modification.
   *
   * @param args the tool arguments supplied by the LLM
   * @return the result from the wrapped tool
   */
  override suspend fun execute(args: A): B = wrapped.execute(args)
}
