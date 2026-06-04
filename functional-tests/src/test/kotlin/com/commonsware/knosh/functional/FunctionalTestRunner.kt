@file:Suppress("detekt:MatchingDeclarationName")

package com.commonsware.knosh.functional

import ai.koog.prompt.executor.llms.MultiLLMPromptExecutor
import ai.koog.prompt.executor.ollama.client.OllamaClient
import ai.koog.prompt.llm.LLMProvider
import com.commonsware.knosh.agents.AIAgentFactory
import com.commonsware.knosh.api.KnoshApi
import com.commonsware.knosh.common.RuntimeContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import okio.Path.Companion.toPath
import okio.fakefilesystem.FakeFileSystem

/**
 * The result of a [runFunctionalTest] call.
 *
 * @property toolCalls the names of all tools requested by the model during the run, in order
 * @property response the final text response returned by the agent
 */
internal data class FunctionalTestResult(val toolCalls: List<String>, val response: String)

/**
 * Runs a functional test prompt against a real Ollama instance and returns the recorded tool call names and the agent's
 * final text response.
 *
 * Handles the full agent lifecycle: Ollama reachability check, agent config generation, scope/factory/executor setup,
 * prompt execution, and resource cleanup.
 *
 * @param prompt the prompt text to send to the agent
 * @return a [FunctionalTestResult] containing the tool call names and the agent's response
 */
internal suspend fun runFunctionalTest(prompt: String): FunctionalTestResult {
  requireOllamaReachable()

  val fakeFs = FakeFileSystem()
  val agentsDir = (System.getProperty("user.home").toPath()) / ".config" / "knosh" / "agents"

  fakeFs.createDirectories(agentsDir)
  fakeFs.write(agentsDir / "$FUNCTIONAL_AGENT_ID.md") {
    writeUtf8(agentMarkdown("You are a helpful assistant. Use available tools to answer questions accurately."))
  }

  val scope = CoroutineScope(SupervisorJob())
  val factory = AIAgentFactory(scope, context = RuntimeContext(fileSystem = fakeFs))
  val api = KnoshApi(scope, factory = factory)
  val realExecutor = MultiLLMPromptExecutor(LLMProvider.Ollama to OllamaClient(OLLAMA_URL))
  val recordingExecutor = RecordingDelegatingPromptExecutor(realExecutor)

  try {
    val response =
      api.runPrompt(prompt, FUNCTIONAL_AGENT_ID) { id ->
        factory.buildAgent(id, testPromptExecutor = recordingExecutor)
      }

    return FunctionalTestResult(recordingExecutor.recordedToolCallNames, response)
  } finally {
    factory.close()
    realExecutor.close()
    scope.cancel()
  }
}
