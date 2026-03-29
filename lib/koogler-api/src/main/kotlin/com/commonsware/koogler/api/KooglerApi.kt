package com.commonsware.koogler.api

import com.commonsware.koogler.agents.AIAgentFactory
import com.commonsware.koogler.agents.AgentConfigException
import java.io.Closeable
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers

/**
 * Main entry point for running AI agent prompts via Koog.
 *
 * @param scope the coroutine scope used for the config-loading task; must outlive this instance
 * @param dispatcher the coroutine dispatcher used for tool I/O operations
 */
public class KooglerApi(scope: CoroutineScope, dispatcher: CoroutineDispatcher = Dispatchers.IO) : Closeable {
  private val factory = AIAgentFactory(scope, dispatcher)

  /**
   * Runs the given [prompt] through an AI agent and returns the result.
   *
   * @param prompt the prompt text to send to the agent
   * @param agentId the identifier of the agent configuration to use
   * @return the agent's response as a string
   */
  public suspend fun runPrompt(prompt: String, agentId: String): String =
    try {
      factory.buildAgent(agentId).run(prompt)
    } catch (e: AgentConfigException) {
      e.message ?: "Unknown agent configuration error"
    }

  override fun close() {
    factory.close()
  }
}
