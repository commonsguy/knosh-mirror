package com.commonsware.koogler.api

import ai.koog.agents.core.agent.AIAgent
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
 * @param factory the [AIAgentFactory] used to build agents; defaults to a new instance backed by [scope] and
 *   [dispatcher]
 */
public class KooglerApi(
  scope: CoroutineScope,
  dispatcher: CoroutineDispatcher = Dispatchers.IO,
  private val factory: AIAgentFactory = AIAgentFactory(scope, dispatcher),
) : Closeable {
  /**
   * Runs the given [prompt] through an AI agent and returns the result.
   *
   * @param prompt the prompt text to send to the agent
   * @param agentId the identifier of the agent configuration to use
   * @param buildAgent a suspending function that receives the agent ID and returns a configured [AIAgent]; defaults to
   *   delegating to [factory]
   * @return the agent's response as a string, or an error message if the agent configuration is invalid
   */
  public suspend fun runPrompt(
    prompt: String,
    agentId: String,
    buildAgent: suspend (String) -> AIAgent<String, String> = { factory.buildAgent(it) },
  ): String =
    try {
      buildAgent(agentId).run(prompt)
    } catch (e: AgentConfigException) {
      e.message ?: "Unknown agent configuration error"
    }

  override fun close() {
    factory.close()
  }
}
