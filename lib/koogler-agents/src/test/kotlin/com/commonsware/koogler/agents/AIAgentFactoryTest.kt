package com.commonsware.koogler.agents

import ai.koog.agents.core.agent.AIAgent
import ai.koog.agents.core.tools.ToolDescriptor
import ai.koog.prompt.dsl.ModerationResult
import ai.koog.prompt.dsl.Prompt
import ai.koog.prompt.executor.llms.all.simpleOllamaAIExecutor
import ai.koog.prompt.executor.model.PromptExecutor
import ai.koog.prompt.llm.LLMProvider
import ai.koog.prompt.llm.LLModel
import ai.koog.prompt.message.Message
import ai.koog.prompt.message.ResponseMetaInfo
import ai.koog.prompt.streaming.StreamFrame
import de.infix.testBalloon.framework.core.testSuite
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.writeText
import kotlin.time.Instant
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow

private class CapturingPromptExecutor : PromptExecutor() {
  val capturedPrompts = mutableListOf<Prompt>()

  override suspend fun execute(prompt: Prompt, model: LLModel, tools: List<ToolDescriptor>): List<Message.Response> {
    capturedPrompts += prompt

    return listOf(Message.Assistant("mock response", ResponseMetaInfo(Instant.DISTANT_PAST)))
  }

  override fun executeStreaming(prompt: Prompt, model: LLModel, tools: List<ToolDescriptor>): Flow<StreamFrame> =
    throw UnsupportedOperationException()

  override suspend fun moderate(prompt: Prompt, model: LLModel): ModerationResult =
    throw UnsupportedOperationException()

  @Suppress("EmptyFunctionBlock") override fun close() {}
}

val AIAgentFactoryTest by testSuite {
  // ── requireApiKey ─────────────────────────────────────────────────────────

  test("requireApiKey returns config value when present") {
    val result = requireApiKey("sk-from-config", "UNUSED_ENV", "test-provider") { null }

    result shouldBe "sk-from-config"
  }

  test("requireApiKey falls back to env var when config value is null") {
    val result =
      requireApiKey(null, "MY_API_KEY", "test-provider") { varName ->
        if (varName == "MY_API_KEY") "sk-from-env" else null
      }

    result shouldBe "sk-from-env"
  }

  test("requireApiKey throws when both config and env are missing") {
    shouldThrow<AgentConfigException> { requireApiKey(null, "MISSING_KEY", "test-provider") { null } }
  }

  test("requireApiKey error message identifies the provider") {
    shouldThrow<AgentConfigException> { requireApiKey(null, "MISSING_KEY", "test-provider") { null } }
      .message shouldContain "test-provider"
  }

  test("requireApiKey error message identifies the env var") {
    shouldThrow<AgentConfigException> { requireApiKey(null, "MISSING_KEY", "test-provider") { null } }
      .message shouldContain "MISSING_KEY"
  }

  test("requireApiKey prefers config value over env var") {
    val result = requireApiKey("sk-config", "MY_KEY", "test-provider") { "sk-env" }

    result shouldBe "sk-config"
  }

  // ── system prompt ─────────────────────────────────────────────────────────

  test("system prompt appears in agent messages") {
    val agent =
      AIAgent(
        promptExecutor = simpleOllamaAIExecutor("http://localhost:11434"),
        llmModel =
          LLModel(provider = LLMProvider.Ollama, id = "test-model", capabilities = listOf(), contextLength = 131_072L),
        systemPrompt = "You are a helpful assistant.",
      )

    val systemMessages = agent.agentConfig.prompt.messages.filterIsInstance<Message.System>()

    systemMessages shouldHaveSize 1
    systemMessages.first().content shouldBe "You are a helpful assistant."
  }

  test("agent messages contains exactly one system message when system prompt is set") {
    val agent =
      AIAgent(
        promptExecutor = simpleOllamaAIExecutor("http://localhost:11434"),
        llmModel =
          LLModel(provider = LLMProvider.Ollama, id = "test-model", capabilities = listOf(), contextLength = 131_072L),
        systemPrompt = "Be concise.",
      )

    agent.agentConfig.prompt.messages.filterIsInstance<Message.System>() shouldHaveSize 1
  }

  // ── buildAgent() integration ──────────────────────────────────────────────

  val agentsDir: Path = Files.createTempDirectory("koogler-factory-integration-test")
  val factory = AIAgentFactory(CoroutineScope(SupervisorJob()))

  fun writeTestAgent(id: String, systemPrompt: String = "You are a test assistant.") {
    agentsDir.resolve("$id.md").writeText("---\nmodel: ollama/test-model\n---\n$systemPrompt")
  }

  test("buildAgent() returns agent result from mock executor") {
    writeTestAgent("echo-agent")
    val executor = CapturingPromptExecutor()

    val agent = factory.buildAgent("echo-agent", testPromptExecutor = executor, testAgentsDir = agentsDir)
    val result = agent.run("hello")

    result shouldBe "mock response"
  }

  test("buildAgent() routes user message to executor") {
    writeTestAgent("echo-agent")
    val executor = CapturingPromptExecutor()

    val agent = factory.buildAgent("echo-agent", testPromptExecutor = executor, testAgentsDir = agentsDir)
    agent.run("test input")

    val userMessages = executor.capturedPrompts.last().messages.filterIsInstance<Message.User>()
    userMessages shouldHaveSize 1
    userMessages.first().content shouldBe "test input"
  }

  test("buildAgent() throws AgentConfigException for unknown agentId") {
    shouldThrow<AgentConfigException> {
      factory.buildAgent("nonexistent", testPromptExecutor = CapturingPromptExecutor(), testAgentsDir = agentsDir)
    }
  }
}
