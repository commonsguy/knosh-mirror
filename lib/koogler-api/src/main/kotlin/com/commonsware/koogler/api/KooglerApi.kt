package com.commonsware.koogler.api

import ai.koog.agents.core.agent.AIAgent
import ai.koog.agents.core.tools.ToolRegistry
import ai.koog.prompt.executor.llms.all.simpleOllamaAIExecutor
import ai.koog.prompt.llm.LLMCapability
import ai.koog.prompt.llm.LLMProvider
import ai.koog.prompt.llm.LLModel
import com.commonsware.koogler.tools.TextReadTool
import com.commonsware.koogler.tools.TextWriteTool
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers

/**
 * Runs a prompt through the Koogler agent and returns the result.
 *
 * @param prompt the prompt to send to the agent
 * @param dispatcher the coroutine dispatcher to use for the work (default: IO)
 * @return the agent's response, or null if the agent produced no output
 */
public suspend fun runPrompt(prompt: String, dispatcher: CoroutineDispatcher = Dispatchers.IO): String {
  val agent =
    AIAgent(
      promptExecutor = simpleOllamaAIExecutor("http://192.168.11.203:11434"),
      llmModel =
        LLModel(
          provider = LLMProvider.Ollama,
          id = "nemotron-3-nano:latest",
          capabilities = listOf(LLMCapability.Temperature, LLMCapability.Schema.JSON.Basic, LLMCapability.Tools),
          contextLength = 131_072,
        ),
      toolRegistry = buildToolRegistry(dispatcher),
    )

  return agent.run(prompt)
}

private fun buildToolRegistry(dispatcher: CoroutineDispatcher): ToolRegistry = ToolRegistry {
  tool(TextReadTool(dispatcher))
  tool(TextWriteTool(dispatcher))
}
