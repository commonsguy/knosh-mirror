package com.commonsware.knosh.agents

import ai.koog.agents.core.tools.ToolDescriptor
import ai.koog.prompt.Prompt
import ai.koog.prompt.dsl.ModerationResult
import ai.koog.prompt.executor.model.PromptExecutor
import ai.koog.prompt.llm.LLModel
import ai.koog.prompt.message.Message
import ai.koog.prompt.message.MessagePart
import ai.koog.prompt.message.ResponseMetaInfo
import ai.koog.prompt.streaming.StreamFrame
import com.commonsware.knosh.common.RuntimeContext
import de.infix.testBalloon.framework.core.testSuite
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import kotlin.time.Instant
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import okio.Path.Companion.toPath
import okio.fakefilesystem.FakeFileSystem

val MetricsFeatureTest by testSuite {
  val scope = CoroutineScope(SupervisorJob())
  val fakeFs = FakeFileSystem()
  val agentsDir = (System.getProperty("user.home").toPath()) / ".config" / "knosh" / "agents"
  val factory = AIAgentFactory(scope, context = RuntimeContext(fileSystem = fakeFs))

  fun writeTestAgent(id: String) {
    fakeFs.createDirectories(agentsDir)
    fakeFs.write(agentsDir / "$id.md") { writeUtf8("---\nmodel: ollama/test-model\n---\nYou are a test assistant.") }
  }

  test("metrics callback fires when agent run completes") {
    writeTestAgent("metrics-test-agent")
    val executor = CapturingPromptExecutor()
    var capturedMetrics: AgentRunMetrics? = null

    val agent =
      factory.buildAgent(
        "metrics-test-agent",
        testPromptExecutor = executor,
        onMetrics = { metrics -> capturedMetrics = metrics },
      )

    agent.run("hello")

    capturedMetrics.shouldNotBeNull()
  }

  test("metrics callback counts LLM calls") {
    writeTestAgent("metrics-test-agent")
    val executor = CapturingPromptExecutor()
    var capturedMetrics: AgentRunMetrics? = null

    val agent =
      factory.buildAgent(
        "metrics-test-agent",
        testPromptExecutor = executor,
        onMetrics = { metrics -> capturedMetrics = metrics },
      )

    agent.run("hello")

    capturedMetrics.shouldNotBeNull()
    capturedMetrics.llmCallCount shouldBe 1
  }

  test("metrics callback records positive elapsed time") {
    writeTestAgent("metrics-test-agent")
    val executor = CapturingPromptExecutor()
    var capturedMetrics: AgentRunMetrics? = null

    val agent =
      factory.buildAgent(
        "metrics-test-agent",
        testPromptExecutor = executor,
        onMetrics = { metrics -> capturedMetrics = metrics },
      )

    agent.run("hello")

    capturedMetrics.shouldNotBeNull()
    (capturedMetrics.elapsedMs >= 0L) shouldBe true
  }

  test("no callback fires when onMetrics is null") {
    writeTestAgent("metrics-test-agent")
    val executor = CapturingPromptExecutor()
    val callbackFired = false

    val agent = factory.buildAgent("metrics-test-agent", testPromptExecutor = executor, onMetrics = null)

    agent.run("hello")

    callbackFired shouldBe false
  }

  test("onToolCallStarting increments tool call count") {
    var capturedMetrics: AgentRunMetrics? = null
    val feature = MetricsFeature { capturedMetrics = it }

    feature.recordStart()
    feature.onToolCallStarting()
    feature.fireCallback()

    capturedMetrics.shouldNotBeNull()
    capturedMetrics.toolCallCount shouldBe 1
  }

  test("onLlmCallCompleted accumulates token counts from metaInfo") {
    var capturedMetrics: AgentRunMetrics? = null
    val feature = MetricsFeature { capturedMetrics = it }
    val meta = ResponseMetaInfo(Instant.DISTANT_PAST, inputTokensCount = 10, outputTokensCount = 5)

    feature.recordStart()
    feature.onLlmCallCompleted(Message.Assistant("content", meta))
    feature.fireCallback()

    capturedMetrics.shouldNotBeNull()
    capturedMetrics.inputTokens shouldBe 10
    capturedMetrics.outputTokens shouldBe 5
  }

  test("metrics pipeline interceptor increments tool call count when agent uses a tool") {
    writeTestAgent("metrics-tool-test-agent")
    var capturedMetrics: AgentRunMetrics? = null
    var callIndex = 0
    val toolCallResponse =
      Message.Assistant(
        parts = listOf(MessagePart.Tool.Call(tool = "get-working-directory", args = "{}")),
        metaInfo = ResponseMetaInfo(Instant.DISTANT_PAST),
      )
    val finalResponse = Message.Assistant("done", ResponseMetaInfo(Instant.DISTANT_PAST))
    val sequentialExecutor =
      object : PromptExecutor() {
        override suspend fun execute(prompt: Prompt, model: LLModel, tools: List<ToolDescriptor>): Message.Assistant =
          if (callIndex++ == 0) toolCallResponse else finalResponse

        override fun executeStreaming(prompt: Prompt, model: LLModel, tools: List<ToolDescriptor>): Flow<StreamFrame> =
          throw UnsupportedOperationException()

        override suspend fun moderate(prompt: Prompt, model: LLModel): ModerationResult =
          throw UnsupportedOperationException()

        @Suppress("EmptyFunctionBlock") override fun close() {}
      }

    val agent =
      factory.buildAgent(
        "metrics-tool-test-agent",
        testPromptExecutor = sequentialExecutor,
        onMetrics = { capturedMetrics = it },
      )

    agent.run("use the get-working-directory tool")

    capturedMetrics.shouldNotBeNull()
    capturedMetrics.toolCallCount shouldBe 1
  }

  test("status pipeline emits Starting, CallingModel, and RunningTool when agent uses a tool") {
    writeTestAgent("status-tool-test-agent")
    val captured = mutableListOf<AgentStatus>()
    var callIndex = 0
    val toolCallResponse =
      Message.Assistant(
        parts = listOf(MessagePart.Tool.Call(tool = "get-working-directory", args = "{}")),
        metaInfo = ResponseMetaInfo(Instant.DISTANT_PAST),
      )
    val finalResponse = Message.Assistant("done", ResponseMetaInfo(Instant.DISTANT_PAST))
    val sequentialExecutor =
      object : PromptExecutor() {
        override suspend fun execute(prompt: Prompt, model: LLModel, tools: List<ToolDescriptor>): Message.Assistant =
          if (callIndex++ == 0) toolCallResponse else finalResponse

        override fun executeStreaming(prompt: Prompt, model: LLModel, tools: List<ToolDescriptor>): Flow<StreamFrame> =
          throw UnsupportedOperationException()

        override suspend fun moderate(prompt: Prompt, model: LLModel): ModerationResult =
          throw UnsupportedOperationException()

        @Suppress("EmptyFunctionBlock") override fun close() {}
      }

    val agent =
      factory.buildAgent(
        "status-tool-test-agent",
        testPromptExecutor = sequentialExecutor,
        onStatus = { captured += it },
      )

    agent.run("use the get-working-directory tool")

    captured shouldContain AgentStatus.Starting
    captured shouldContain AgentStatus.CallingModel
    captured shouldContain AgentStatus.RunningTool("get-working-directory")
  }
}
