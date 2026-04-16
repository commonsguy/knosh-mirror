package com.commonsware.koogler.api

import ai.koog.prompt.message.Message
import com.commonsware.koogler.agents.AIAgentFactory
import com.commonsware.koogler.agents.AgentConfigException
import com.commonsware.koogler.agents.CapturingPromptExecutor
import de.infix.testBalloon.framework.core.testSuite
import dev.shivathapaa.logger.api.LogLevel
import dev.shivathapaa.logger.api.LoggerFactory
import dev.shivathapaa.logger.core.LoggerConfig
import dev.shivathapaa.logger.sink.TestSink
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.writeText
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob

val KooglerApiTest by testSuite {
  val scope = CoroutineScope(SupervisorJob())
  val agentsDir: Path = Files.createTempDirectory("koogler-api-test")
  val factory = AIAgentFactory(scope)

  fun writeTestAgent(id: String, systemPrompt: String = "You are a test assistant.") {
    agentsDir.resolve("$id.md").writeText("---\nmodel: ollama/test-model\n---\n$systemPrompt")
  }

  val api = KooglerApi(scope, factory = factory)

  test("runPrompt() returns agent response") {
    writeTestAgent("echo-agent")
    val executor = CapturingPromptExecutor()

    val result =
      api.runPrompt("hello", "echo-agent") { agentId ->
        factory.buildAgent(agentId, testPromptExecutor = executor, testAgentsDir = agentsDir)
      }

    result shouldBe "mock response"
  }

  test("runPrompt() routes prompt text to agent") {
    writeTestAgent("echo-agent")
    val executor = CapturingPromptExecutor()

    api.runPrompt("test input", "echo-agent") { agentId ->
      factory.buildAgent(agentId, testPromptExecutor = executor, testAgentsDir = agentsDir)
    }

    val userMessages = executor.capturedPrompts.last().messages.filterIsInstance<Message.User>()
    userMessages shouldHaveSize 1
    userMessages.first().content shouldBe "test input"
  }

  test("runPrompt() returns error message for unknown agentId") {
    val result = api.runPrompt("hello", "nonexistent") { throw AgentConfigException("agent 'nonexistent' not found") }

    result shouldBe "agent 'nonexistent' not found"
  }

  test("runPrompt() uses default buildAgent when none provided and returns error message for missing agent") {
    val result = api.runPrompt("hello", "nonexistent-koogler-xyz-test-agent")

    result shouldContain "not found"
  }

  test("close() delegates to factory without error") {
    val closeable = KooglerApi(CoroutineScope(SupervisorJob()))

    closeable.close()
  }

  test("runPrompt() logs ERROR and returns message for unexpected exception") {
    val sink = TestSink()
    LoggerFactory.install(LoggerConfig.Builder().minLevel(LogLevel.ERROR).addSink(sink).build())
    val testApi = KooglerApi(scope, factory = factory)

    @Suppress("TooGenericExceptionThrown")
    val result = testApi.runPrompt("hello", "boom") { throw RuntimeException("kaboom") }

    sink.hasLevel(LogLevel.ERROR) shouldBe true
    sink.messagesWithLevel(LogLevel.ERROR).first() shouldContain "kaboom"
    result shouldContain "kaboom"
  }

  test("runPrompt() logs ERROR and returns message for AgentConfigException") {
    val sink = TestSink()
    LoggerFactory.install(LoggerConfig.Builder().minLevel(LogLevel.ERROR).addSink(sink).build())
    val testApi = KooglerApi(scope, factory = factory)

    val result = testApi.runPrompt("hello", "bad-agent") { throw AgentConfigException("bad config") }

    sink.hasLevel(LogLevel.ERROR) shouldBe true
    sink.messagesWithLevel(LogLevel.ERROR).first() shouldContain "bad config"
    result shouldContain "bad config"
  }

  test("runPrompt() uses fallback message when exception has no message") {
    val sink = TestSink()
    LoggerFactory.install(LoggerConfig.Builder().minLevel(LogLevel.ERROR).addSink(sink).build())
    val testApi = KooglerApi(scope, factory = factory)

    @Suppress("TooGenericExceptionThrown")
    val result = testApi.runPrompt("hello", "boom") { throw RuntimeException() }

    sink.hasLevel(LogLevel.ERROR) shouldBe true
    result shouldBe "Unexpected error running agent 'boom'"
  }
}
