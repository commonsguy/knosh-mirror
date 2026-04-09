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

val TextReadFunctionalTest by testSuite {
  test("agent calls text-read tool when asked to read a file") {
    requireOllamaReachable()

    val agentsDir = Files.createTempDirectory("koogler-functional-agents")

    agentsDir
      .resolve("$FUNCTIONAL_AGENT_ID.md")
      .writeText(agentMarkdown("You are a helpful assistant. Use available tools to answer questions accurately."))

    val workDir = Files.createTempDirectory("koogler-functional-work")
    val testFile = workDir.resolve("secret.txt")

    testFile.writeText("The secret word is: KOOGLER")

    val scope = CoroutineScope(SupervisorJob())
    val factory = AIAgentFactory(scope)
    val api = KooglerApi(scope, factory = factory)
    val realExecutor = MultiLLMPromptExecutor(LLMProvider.Ollama to OllamaClient(OLLAMA_URL))
    val recordingExecutor = RecordingDelegatingPromptExecutor(realExecutor)

    try {
      api.runPrompt(
        "Read the file at ${testFile.toAbsolutePath()} and tell me the secret word.",
        FUNCTIONAL_AGENT_ID,
      ) { id ->
        factory.buildAgent(id, testPromptExecutor = recordingExecutor, testAgentsDir = agentsDir)
      }

      recordingExecutor.recordedToolCallNames shouldContain "text-read"
    } finally {
      factory.close()
      realExecutor.close()
      scope.cancel()
    }
  }
}
