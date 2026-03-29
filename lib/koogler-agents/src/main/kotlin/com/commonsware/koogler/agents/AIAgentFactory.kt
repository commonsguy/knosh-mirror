package com.commonsware.koogler.agents

import ai.koog.agents.core.agent.AIAgent
import ai.koog.prompt.executor.llms.all.simpleOllamaAIExecutor
import ai.koog.prompt.llm.LLMCapability
import ai.koog.prompt.llm.LLMProvider
import ai.koog.prompt.llm.LLModel
import java.io.Closeable
import java.nio.file.Path
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async

/**
 * Creates [AIAgent] instances configured with the full Koogler tool set.
 *
 * Reads `~/.config/koogler/koogler.json` eagerly at construction using [scope]. If the file does not exist, built-in
 * defaults are used. I/O errors or invalid JSON cause [KooglerConfigException] to propagate from [buildAgent].
 *
 * @param scope the coroutine scope used to launch the config-loading task; must outlive this factory
 * @param dispatcher the coroutine dispatcher used for tool I/O operations
 */
public class AIAgentFactory(scope: CoroutineScope, dispatcher: CoroutineDispatcher = Dispatchers.IO) : Closeable {
  private val kooglerConfigDeferred: Deferred<KooglerConfig> = scope.async {
    loadKooglerConfig(dispatcher = dispatcher)
  }
  private val toolSet = KooglerToolSet(dispatcher)

  /**
   * Builds an [AIAgent] ready to run a single prompt.
   *
   * @param agentId the identifier of the agent configuration to use
   * @return a configured [AIAgent] instance
   * @throws AgentConfigException if the agent configuration is invalid or uses an unsupported model provider
   * @throws KooglerConfigException if the global config file exists but cannot be read or parsed
   */
  public suspend fun buildAgent(agentId: String): AIAgent<String, String> {
    val kooglerConfig = kooglerConfigDeferred.await()
    val agentsDir = Path.of(expandHome(kooglerConfig.agentsDir))
    val agentConfig = loadAgentConfig(agentId, toolSet.knownToolNames, agentsDir)

    if (agentConfig.modelProvider != "ollama") {
      throw AgentConfigException(
        "Agent '$agentId' uses unsupported model provider '${agentConfig.modelProvider}': only 'ollama' is supported"
      )
    }

    return AIAgent(
      promptExecutor = simpleOllamaAIExecutor(kooglerConfig.ollamaURL),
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
