package com.commonsware.koogler.api

import com.commonsware.koogler.agents.AIAgentFactory
import java.io.Closeable
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers

/**
 * Main entry point for running AI agent prompts via Koog.
 *
 * @param dispatcher the coroutine dispatcher used for tool I/O operations
 */
public class KooglerApi(dispatcher: CoroutineDispatcher = Dispatchers.IO) : Closeable {
  private val factory = AIAgentFactory(dispatcher)

  /**
   * Runs the given [prompt] through an AI agent and returns the result.
   *
   * @param prompt the prompt text to send to the agent
   * @return the agent's response as a string
   */
  public suspend fun runPrompt(prompt: String): String = factory.buildAgent().run(prompt)

  override fun close() {
    factory.close()
  }
}
