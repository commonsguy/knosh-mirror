package com.commonsware.koogler.agents

import ai.koog.agents.core.agent.AIAgent
import ai.koog.prompt.executor.llms.all.simpleOllamaAIExecutor
import ai.koog.prompt.llm.LLMCapability
import ai.koog.prompt.llm.LLMProvider
import ai.koog.prompt.llm.LLModel
import java.io.Closeable
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers

/**
 * Creates [AIAgent] instances configured with the full Koogler tool set.
 *
 * @param dispatcher the coroutine dispatcher used for tool I/O operations
 */
public class AIAgentFactory(dispatcher: CoroutineDispatcher = Dispatchers.IO) : Closeable {
  private val toolSet = KooglerToolSet(dispatcher)

  /**
   * Builds an [AIAgent] ready to run a single prompt.
   *
   * @param agentId the identifier of the agent configuration to use
   * @return a configured [AIAgent] instance
   * @throws AgentConfigException if the agent configuration is invalid or uses an unsupported model provider
   */
  public fun buildAgent(agentId: String): AIAgent<String, String> {
    val agentConfig = loadAgentConfig(agentId, toolSet.knownToolNames)

    if (agentConfig.modelProvider != "ollama") {
      throw AgentConfigException(
        "Agent '$agentId' uses unsupported model provider '${agentConfig.modelProvider}': only 'ollama' is supported"
      )
    }

    return AIAgent(
      promptExecutor = simpleOllamaAIExecutor("http://192.168.11.203:11434"),
      llmModel =
        LLModel(
          provider = LLMProvider.Ollama,
          id = agentConfig.modelName,
          capabilities = listOf(LLMCapability.Temperature, LLMCapability.Schema.JSON.Basic, LLMCapability.Tools),
          contextLength = agentConfig.contextLength,
        ),
      toolRegistry = toolSet.build(agentConfig),
      temperature = agentConfig.temperature,
    )
  }

  override fun close() {
    toolSet.close()
  }
}
