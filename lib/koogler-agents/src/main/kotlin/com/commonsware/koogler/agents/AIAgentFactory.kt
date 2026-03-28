package com.commonsware.koogler.agents

import ai.koog.agents.core.agent.AIAgent
import ai.koog.agents.core.tools.ToolRegistry
import ai.koog.prompt.executor.llms.all.simpleOllamaAIExecutor
import ai.koog.prompt.llm.LLMCapability
import ai.koog.prompt.llm.LLMProvider
import ai.koog.prompt.llm.LLModel
import com.commonsware.koogler.tools.CreateDirectoryTool
import com.commonsware.koogler.tools.DeleteFileTool
import com.commonsware.koogler.tools.FileInfoTool
import com.commonsware.koogler.tools.GetWorkingDirectoryTool
import com.commonsware.koogler.tools.GlobTool
import com.commonsware.koogler.tools.GrepTool
import com.commonsware.koogler.tools.ListDirectoryTreeTool
import com.commonsware.koogler.tools.MoveContentTool
import com.commonsware.koogler.tools.TextEditTool
import com.commonsware.koogler.tools.TextReadTool
import com.commonsware.koogler.tools.TextWriteTool
import com.commonsware.koogler.tools.WebFetchTool
import io.ktor.client.HttpClient
import io.ktor.client.engine.cio.CIO
import io.ktor.client.plugins.HttpTimeout
import java.io.Closeable
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers

/**
 * Creates [AIAgent] instances configured with the full Koogler tool set.
 *
 * @param dispatcher the coroutine dispatcher used for tool I/O operations
 */
public class AIAgentFactory(private val dispatcher: CoroutineDispatcher = Dispatchers.IO) : Closeable {
  private val httpClient = HttpClient(CIO) { install(HttpTimeout) }

  // Built once; tools are stateless with respect to individual prompts.
  private val toolRegistry: ToolRegistry = ToolRegistry {
    tool(CreateDirectoryTool(dispatcher))
    tool(DeleteFileTool(dispatcher))
    tool(FileInfoTool(dispatcher))
    tool(ListDirectoryTreeTool(dispatcher))
    tool(GetWorkingDirectoryTool())
    tool(GlobTool(dispatcher))
    tool(GrepTool(dispatcher))
    tool(MoveContentTool(dispatcher))
    tool(TextEditTool(dispatcher))
    tool(TextReadTool(dispatcher))
    tool(TextWriteTool(dispatcher))
    tool(WebFetchTool(httpClient))
  }

  /**
   * Builds an [AIAgent] ready to run a single prompt.
   *
   * @param agentId the identifier of the agent configuration to use
   * @return a configured [AIAgent] instance
   * @throws AgentConfigException if the agent configuration is invalid or uses an unsupported model provider
   */
  public fun buildAgent(agentId: String): AIAgent<String, String> {
    val knownToolNames = toolRegistry.tools.map { it.name }.toSet()
    val agentConfig = loadAgentConfig(agentId, knownToolNames)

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
      toolRegistry = toolRegistry,
      temperature = agentConfig.temperature,
    )
  }

  override fun close() {
    httpClient.close()
  }
}
