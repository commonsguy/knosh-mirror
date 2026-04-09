package com.commonsware.koogler.functional

import ai.koog.prompt.executor.llms.MultiLLMPromptExecutor
import ai.koog.prompt.executor.ollama.client.OllamaClient
import ai.koog.prompt.llm.LLMProvider
import com.commonsware.koogler.agents.AIAgentFactory
import com.commonsware.koogler.api.KooglerApi
import de.infix.testBalloon.framework.core.testSuite
import io.kotest.matchers.collections.shouldContain
import java.nio.file.Files
import kotlin.io.path.writeText
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel

val GetWorkingDirectoryFunctionalTest by testSuite {
  test("agent calls get-working-directory tool when asked for the working directory") {
    requireOllamaReachable()

    val agentsDir = Files.createTempDirectory("koogler-functional-agents")

    agentsDir
      .resolve("$FUNCTIONAL_AGENT_ID.md")
      .writeText(agentMarkdown("You are a helpful assistant. Use available tools to answer questions accurately."))

    val scope = CoroutineScope(SupervisorJob())
    val factory = AIAgentFactory(scope)
    val api = KooglerApi(scope, factory = factory)
    val realExecutor = MultiLLMPromptExecutor(LLMProvider.Ollama to OllamaClient(OLLAMA_URL))
    val recordingExecutor = RecordingDelegatingPromptExecutor(realExecutor)

    try {
      api.runPrompt("What is the current working directory?", FUNCTIONAL_AGENT_ID) { id ->
        factory.buildAgent(id, testPromptExecutor = recordingExecutor, testAgentsDir = agentsDir)
      }

      recordingExecutor.recordedToolCallNames shouldContain "get-working-directory"
    } finally {
      factory.close()
      realExecutor.close()
      scope.cancel()
    }
  }
}
