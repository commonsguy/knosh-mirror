package com.commonsware.koogler.api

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
 * Main entry point for running AI agent prompts via Koog.
 *
 * @param dispatcher the coroutine dispatcher used for tool I/O operations
 */
public class KooglerApi(private val dispatcher: CoroutineDispatcher = Dispatchers.IO) : Closeable {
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
   * Runs the given [prompt] through an AI agent and returns the result.
   *
   * @param prompt the prompt text to send to the agent
   * @return the agent's response as a string
   */
  public suspend fun runPrompt(prompt: String): String {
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
        toolRegistry = toolRegistry,
      )

    return agent.run(prompt)
  }

  override fun close() {
    httpClient.close()
  }
}
