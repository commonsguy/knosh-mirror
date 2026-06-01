package com.commonsware.knosh.api

import ai.koog.prompt.message.Message
import com.commonsware.knosh.agents.AIAgentFactory
import com.commonsware.knosh.agents.AgentConfigException
import com.commonsware.knosh.agents.CapturingPromptExecutor
import de.infix.testBalloon.framework.core.testSuite
import dev.shivathapaa.logger.api.LogLevel
import dev.shivathapaa.logger.api.LoggerFactory
import dev.shivathapaa.logger.core.LoggerConfig
import dev.shivathapaa.logger.sink.TestSink
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import java.nio.file.Files
import kotlin.io.path.writeText
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import okio.Path
import okio.Path.Companion.toPath

val KnoshApiTest by testSuite {
  val scope = CoroutineScope(SupervisorJob())
  val agentsDirNio: java.nio.file.Path = Files.createTempDirectory("knosh-api-test")
  val agentsDir: Path = agentsDirNio.toString().toPath()
  val factory = AIAgentFactory(scope)

  fun writeTestAgent(id: String, systemPrompt: String = "You are a test assistant.") {
    agentsDirNio.resolve("$id.md").writeText("---\nmodel: ollama/test-model\n---\n$systemPrompt")
  }

  val api = KnoshApi(scope, factory = factory)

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
    userMessages.first().textContent() shouldBe "test input"
  }

  test("runPrompt() returns error message for unknown agentId") {
    val result = api.runPrompt("hello", "nonexistent") { throw AgentConfigException("agent 'nonexistent' not found") }

    result shouldBe "agent 'nonexistent' not found"
  }

  test("runPrompt() uses default buildAgent when none provided and returns error message for missing agent") {
    val result = api.runPrompt("hello", "nonexistent-knosh-xyz-test-agent")

    result shouldContain "not found"
  }

  test("close() delegates to factory without error") {
    val closeable = KnoshApi(CoroutineScope(SupervisorJob()))

    closeable.close()
  }

  test("runPrompt() logs ERROR and returns message for unexpected exception") {
    val sink = TestSink()
    LoggerFactory.install(LoggerConfig.Builder().minLevel(LogLevel.ERROR).addSink(sink).build())
    val testApi = KnoshApi(scope, factory = factory)

    @Suppress("TooGenericExceptionThrown")
    val result = testApi.runPrompt("hello", "boom") { throw RuntimeException("kaboom") }

    sink.hasLevel(LogLevel.ERROR) shouldBe true
    sink.messagesWithLevel(LogLevel.ERROR).first() shouldContain "kaboom"
    result shouldContain "kaboom"
  }

  test("runPrompt() logs ERROR and returns message for AgentConfigException") {
    val sink = TestSink()
    LoggerFactory.install(LoggerConfig.Builder().minLevel(LogLevel.ERROR).addSink(sink).build())
    val testApi = KnoshApi(scope, factory = factory)

    val result = testApi.runPrompt("hello", "bad-agent") { throw AgentConfigException("bad config") }

    sink.hasLevel(LogLevel.ERROR) shouldBe true
    sink.messagesWithLevel(LogLevel.ERROR).first() shouldContain "bad config"
    result shouldContain "bad config"
  }

  test("runPrompt() uses fallback message when exception has no message") {
    val sink = TestSink()
    LoggerFactory.install(LoggerConfig.Builder().minLevel(LogLevel.ERROR).addSink(sink).build())
    val testApi = KnoshApi(scope, factory = factory)

    @Suppress("TooGenericExceptionThrown") val result = testApi.runPrompt("hello", "boom") { throw RuntimeException() }

    sink.hasLevel(LogLevel.ERROR) shouldBe true
    result shouldBe "Unexpected error running agent 'boom'"
  }

  test("runPrompt() forwards maxIterations through buildAgent lambda") {
    writeTestAgent("echo-agent")
    var capturedIterations = -1

    api.runPrompt("hello", "echo-agent", config = AgentRunConfig(maxIterations = 5)) { agentId ->
      factory
        .buildAgent(
          agentId,
          testPromptExecutor = CapturingPromptExecutor(),
          testAgentsDir = agentsDir,
          maxIterations = 5,
        )
        .also { capturedIterations = it.agentConfig.maxAgentIterations }
    }

    capturedIterations shouldBe 5
  }

  test("runPrompt() does not retry when KnoshException is thrown from buildAgent") {
    var callCount = 0
    val result =
      api.runPrompt("hello", "boom", config = AgentRunConfig(retryPolicy = RetryPolicy(maxRetries = 3))) {
        callCount++
        throw AgentConfigException("bad config")
      }

    callCount shouldBe 1
    result shouldContain "bad config"
  }

  test("runPrompt() retries on non-Knosh exception and succeeds on second attempt") {
    var callCount = 0
    var agentCallCount = 0

    writeTestAgent("echo-agent")

    val result =
      api.runPrompt(
        "hello",
        "echo-agent",
        config = AgentRunConfig(retryPolicy = RetryPolicy(maxRetries = 1, retryDelayMs = 0)),
      ) { agentId ->
        callCount++
        val agent =
          factory.buildAgent(agentId, testPromptExecutor = CapturingPromptExecutor(), testAgentsDir = agentsDir)
        agentCallCount++
        if (agentCallCount == 1) {
          @Suppress("TooGenericExceptionThrown") throw RuntimeException("transient error")
        }
        agent
      }

    callCount shouldBe 2
    result shouldBe "mock response"
  }

  test("runPrompt() exhausts retries and returns error after all attempts fail") {
    var callCount = 0
    val result =
      api.runPrompt(
        "hello",
        "boom",
        config = AgentRunConfig(retryPolicy = RetryPolicy(maxRetries = 2, retryDelayMs = 0)),
      ) {
        callCount++
        @Suppress("TooGenericExceptionThrown") throw RuntimeException("always fails")
      }

    callCount shouldBe 3
    result shouldContain "always fails"
  }

  test("runPrompt() logs WARN on retry attempt") {
    val sink = TestSink()
    LoggerFactory.install(LoggerConfig.Builder().minLevel(LogLevel.WARN).addSink(sink).build())
    val testApi = KnoshApi(scope, factory = factory)

    testApi.runPrompt(
      "hello",
      "boom",
      config = AgentRunConfig(retryPolicy = RetryPolicy(maxRetries = 1, retryDelayMs = 0)),
    ) {
      @Suppress("TooGenericExceptionThrown") throw RuntimeException("transient")
    }

    sink.hasLevel(LogLevel.WARN) shouldBe true
  }

  test("runPrompt() uses exponential backoff delay with retryDelayMs=0 (no real wait)") {
    var callCount = 0
    val result =
      api.runPrompt(
        "hello",
        "boom",
        config = AgentRunConfig(retryPolicy = RetryPolicy(maxRetries = 2, retryDelayMs = 0, exponentialBackoff = true)),
      ) {
        callCount++
        @Suppress("TooGenericExceptionThrown") throw RuntimeException("always fails")
      }

    callCount shouldBe 3
    result shouldContain "always fails"
  }

  test("runPrompt() returns readable error message when agent file has colon in model value") {
    val testScope = CoroutineScope(SupervisorJob())
    val testDirNio = Files.createTempDirectory("knosh-api-colon-model")
    testDirNio
      .resolve("colon-agent.md")
      .writeText(
        """
        ---
        model: ollama/qwen3.6:35b-a3b-nvfp4
        description: agent with colon in model
        ---
        You are a helpful assistant.
        """
          .trimIndent()
      )
    val testFactory = AIAgentFactory(testScope)
    val testApi = KnoshApi(testScope, factory = testFactory)

    val result =
      testApi.runPrompt("hello", "colon-agent") { agentId ->
        testFactory.buildAgent(agentId, testAgentsDir = testDirNio.toString().toPath())
      }

    result shouldContain "malformed frontmatter"
    result shouldNotContain "LinkedHashMap"

    testScope.cancel()
    testApi.close()
  }

  test("AgentRunConfig has expected defaults") {
    val config = AgentRunConfig()

    config.logFullPrompts shouldBe false
    config.logFullToolCalls shouldBe false
    config.maxIterations shouldBe 50
    config.retryPolicy shouldBe RetryPolicy()
    config.allowedToolIds shouldBe null
  }

  test("AgentRunConfig allowedToolIds defaults to null") { AgentRunConfig().allowedToolIds shouldBe null }

  test("AgentRunConfig temperature defaults to null") { AgentRunConfig().temperature shouldBe null }

  test("runPrompt() forwards temperature to buildAgent lambda") {
    writeTestAgent("echo-agent")
    var capturedTemperature: Double? = -1.0

    api.runPrompt("hello", "echo-agent", config = AgentRunConfig(temperature = 0.3)) { agentId ->
      factory
        .buildAgent(
          agentId,
          testPromptExecutor = CapturingPromptExecutor(),
          testAgentsDir = agentsDir,
          temperature = 0.3,
        )
        .also { capturedTemperature = it.agentConfig.prompt.params.temperature }
    }

    capturedTemperature shouldBe 0.3
  }

  test("runPrompt() logs prompt input at INFO") {
    val sink = TestSink()
    LoggerFactory.install(LoggerConfig.Builder().minLevel(LogLevel.INFO).addSink(sink).build())
    val testApi = KnoshApi(scope, factory = factory)
    writeTestAgent("echo-agent")

    testApi.runPrompt("hello world", "echo-agent") { agentId ->
      factory.buildAgent(agentId, testPromptExecutor = CapturingPromptExecutor(), testAgentsDir = agentsDir)
    }

    sink.messagesWithLevel(LogLevel.INFO).any { it?.contains("hello world") == true } shouldBe true
    testApi.close()
  }

  test("runPrompt() logs response at INFO") {
    val sink = TestSink()
    LoggerFactory.install(LoggerConfig.Builder().minLevel(LogLevel.INFO).addSink(sink).build())
    val testApi = KnoshApi(scope, factory = factory)
    writeTestAgent("echo-agent")

    testApi.runPrompt("hello", "echo-agent") { agentId ->
      factory.buildAgent(agentId, testPromptExecutor = CapturingPromptExecutor(), testAgentsDir = agentsDir)
    }

    sink.messagesWithLevel(LogLevel.INFO).any { it?.contains("mock response") == true } shouldBe true
    testApi.close()
  }

  test("runPrompt() truncates prompt longer than threshold when logFullPrompts is false") {
    val sink = TestSink()
    LoggerFactory.install(LoggerConfig.Builder().minLevel(LogLevel.INFO).addSink(sink).build())
    val testApi = KnoshApi(scope, factory = factory)
    val longPrompt = "a".repeat(300)
    writeTestAgent("echo-agent")

    testApi.runPrompt(longPrompt, "echo-agent") { agentId ->
      factory.buildAgent(agentId, testPromptExecutor = CapturingPromptExecutor(), testAgentsDir = agentsDir)
    }

    sink.messagesWithLevel(LogLevel.INFO).any { it?.contains("<redacted:") == true } shouldBe true
    testApi.close()
  }

  test("runPrompt() logs full prompt when logFullPrompts is true") {
    val sink = TestSink()
    LoggerFactory.install(LoggerConfig.Builder().minLevel(LogLevel.INFO).addSink(sink).build())
    val testApi = KnoshApi(scope, factory = factory)
    val longPrompt = "a".repeat(300)
    writeTestAgent("echo-agent")

    testApi.runPrompt(longPrompt, "echo-agent", config = AgentRunConfig(logFullPrompts = true)) { agentId ->
      factory.buildAgent(agentId, testPromptExecutor = CapturingPromptExecutor(), testAgentsDir = agentsDir)
    }

    sink.messagesWithLevel(LogLevel.INFO).any { it == "prompt: $longPrompt" } shouldBe true
    testApi.close()
  }

  test("runPrompt() truncates prompt at first newline when logFullPrompts is false") {
    val sink = TestSink()
    LoggerFactory.install(LoggerConfig.Builder().minLevel(LogLevel.INFO).addSink(sink).build())
    val testApi = KnoshApi(scope, factory = factory)
    val multiLinePrompt = "first line\nsecond line\nthird line"
    writeTestAgent("echo-agent")

    testApi.runPrompt(multiLinePrompt, "echo-agent") { agentId ->
      factory.buildAgent(agentId, testPromptExecutor = CapturingPromptExecutor(), testAgentsDir = agentsDir)
    }

    val infoMessages = sink.messagesWithLevel(LogLevel.INFO)
    infoMessages.any { it?.startsWith("prompt: first line<redacted:") == true } shouldBe true
    infoMessages.any { it?.contains("second line") == true } shouldBe false
    testApi.close()
  }

  test("runPrompt() truncates response at first newline when logFullPrompts is false") {
    val sink = TestSink()
    LoggerFactory.install(LoggerConfig.Builder().minLevel(LogLevel.INFO).addSink(sink).build())
    val testApi = KnoshApi(scope, factory = factory)
    writeTestAgent("echo-agent")
    val executor = CapturingPromptExecutor(response = "first line\nsecond line")

    testApi.runPrompt("hello", "echo-agent") { agentId ->
      factory.buildAgent(agentId, testPromptExecutor = executor, testAgentsDir = agentsDir)
    }

    val infoMessages = sink.messagesWithLevel(LogLevel.INFO)
    infoMessages.any { it?.startsWith("response: first line<redacted:") == true } shouldBe true
    infoMessages.any { it?.contains("second line") == true } shouldBe false
    testApi.close()
  }

  test("runPrompt() does not emit a response INFO entry when agent throws KnoshException") {
    val sink = TestSink()
    LoggerFactory.install(LoggerConfig.Builder().minLevel(LogLevel.INFO).addSink(sink).build())

    api.runPrompt("hello", "bad-agent") { throw AgentConfigException("bad config") }

    // The prompt input entry IS emitted; the response entry is NOT (only the error is at ERROR level)
    sink.messagesWithLevel(LogLevel.INFO).any { it?.contains("mock response") == true } shouldBe false
  }

  test("runPrompt() truncates long prompt with embedded newline when logFullPrompts is false") {
    val sink = TestSink()
    LoggerFactory.install(LoggerConfig.Builder().minLevel(LogLevel.INFO).addSink(sink).build())
    val testApi = KnoshApi(scope, factory = factory)
    val longPromptWithNewline = "a".repeat(100) + "\n" + "b".repeat(100)
    writeTestAgent("echo-agent")

    testApi.runPrompt(longPromptWithNewline, "echo-agent") { agentId ->
      factory.buildAgent(agentId, testPromptExecutor = CapturingPromptExecutor(), testAgentsDir = agentsDir)
    }

    val infoMessages = sink.messagesWithLevel(LogLevel.INFO)
    infoMessages.filterNotNull().any { it.startsWith("prompt: ") && it.contains("<redacted:") } shouldBe true
    testApi.close()
  }

  test("runPrompt() passes null allowedToolIds to buildAgent") {
    writeTestAgent("echo-agent")
    val executor = CapturingPromptExecutor()

    api.runPrompt("hello", "echo-agent", config = AgentRunConfig(allowedToolIds = null)) { agentId ->
      factory.buildAgent(agentId, testPromptExecutor = executor, testAgentsDir = agentsDir, allowedToolIds = null)
    }

    executor.capturedTools.first() shouldHaveSize 12
  }

  test("runPrompt() passes non-null allowedToolIds to buildAgent") {
    writeTestAgent("echo-agent")
    val executor = CapturingPromptExecutor()

    api.runPrompt("hello", "echo-agent", config = AgentRunConfig(allowedToolIds = listOf("text-read"))) { agentId ->
      factory.buildAgent(
        agentId,
        testPromptExecutor = executor,
        testAgentsDir = agentsDir,
        allowedToolIds = listOf("text-read"),
      )
    }

    executor.capturedTools.first().map { it.name } shouldBe listOf("text-read")
  }

  // ── listAgents ─────────────────────────────────────────────────────────────

  test("listAgents returns the agents dir path") {
    val testScope = CoroutineScope(SupervisorJob())
    val testDirNio = Files.createTempDirectory("knosh-api-list-test")
    val testApi = KnoshApi(testScope)

    val listing = testApi.listAgents(testAgentsDir = testDirNio.toString().toPath())

    listing.agentsDir shouldBe testDirNio.toString()

    testScope.cancel()
    testApi.close()
  }

  test("listAgents returns empty agents list when dir has no agents") {
    val testScope = CoroutineScope(SupervisorJob())
    val testDirNio = Files.createTempDirectory("knosh-api-list-empty")
    val testApi = KnoshApi(testScope)

    val listing = testApi.listAgents(testAgentsDir = testDirNio.toString().toPath())

    listing.agents.shouldBeEmpty()

    testScope.cancel()
    testApi.close()
  }

  test("listAgents returns summary for a valid agent") {
    val testScope = CoroutineScope(SupervisorJob())
    val testDirNio = Files.createTempDirectory("knosh-api-list-agent")
    testDirNio
      .resolve("helper.md")
      .writeText(
        """
        ---
        model: anthropic/claude-haiku-4-5
        description: A helper
        ---
        """
          .trimIndent()
      )
    val testApi = KnoshApi(testScope)

    val listing = testApi.listAgents(testAgentsDir = testDirNio.toString().toPath())

    listing.agents shouldHaveSize 1
    listing.agents[0].name shouldBe "helper"
    listing.agents[0].model shouldBe "anthropic/claude-haiku-4-5"
    listing.agents[0].description shouldBe "A helper"

    testScope.cancel()
    testApi.close()
  }

  test("listAgents maps null description from agent entry") {
    val testScope = CoroutineScope(SupervisorJob())
    val testDirNio = Files.createTempDirectory("knosh-api-list-nodesc")
    testDirNio
      .resolve("silent.md")
      .writeText(
        """
        ---
        model: ollama/llama3.2
        ---
        """
          .trimIndent()
      )
    val testApi = KnoshApi(testScope)

    val listing = testApi.listAgents(testAgentsDir = testDirNio.toString().toPath())

    listing.agents[0].description.shouldBeNull()

    testScope.cancel()
    testApi.close()
  }

  test("listAgents without testAgentsDir parameter uses factory default") {
    val testScope = CoroutineScope(SupervisorJob())
    val testDirNio = Files.createTempDirectory("knosh-api-list-default")
    testDirNio
      .resolve("sample.md")
      .writeText(
        """
        ---
        model: ollama/sample-model
        ---
        """
          .trimIndent()
      )
    val testFactory = AIAgentFactory(testScope)
    val testApi = KnoshApi(testScope, factory = testFactory)

    // Call without testAgentsDir to exercise default parameter path
    val listing = testApi.listAgents()

    // listing.agentsDir is a non-empty string; that's enough to confirm it ran
    listing.agentsDir.isNotEmpty() shouldBe true

    testScope.cancel()
    testApi.close()
  }

  test("listAgents maps ParseError to AgentError in errors list") {
    val testScope = CoroutineScope(SupervisorJob())
    val testDirNio = Files.createTempDirectory("knosh-api-list-error")
    testDirNio
      .resolve("bad.md")
      .writeText(
        """
        ---
        model: ollama/name:tag
        ---
        Bad agent.
        """
          .trimIndent()
      )
    val testApi = KnoshApi(testScope)

    val listing = testApi.listAgents(testAgentsDir = testDirNio.toString().toPath())

    listing.errors shouldHaveSize 1
    listing.errors[0].name shouldBe "bad"
    listing.errors[0].message shouldContain "YAML"

    testScope.cancel()
    testApi.close()
  }

  test("listAgents errors list is empty when all agents are valid") {
    val testScope = CoroutineScope(SupervisorJob())
    val testDirNio = Files.createTempDirectory("knosh-api-list-noerr")
    testDirNio
      .resolve("ok.md")
      .writeText(
        """
        ---
        model: ollama/llama3.2
        ---
        OK agent.
        """
          .trimIndent()
      )
    val testApi = KnoshApi(testScope)

    val listing = testApi.listAgents(testAgentsDir = testDirNio.toString().toPath())

    listing.errors.shouldBeEmpty()

    testScope.cancel()
    testApi.close()
  }

  // ── listTools ─────────────────────────────────────────────────────────────

  test("listTools() returns a ToolListing with all registered tools") {
    val result = api.listTools(testAgentsDir = agentsDir)

    result.tools shouldHaveSize allToolIds.size
  }

  test("listTools() returns AllAgentsFullAccess when no agents are defined") {
    val emptyDirNio = Files.createTempDirectory("knosh-list-tools-empty")

    val result = api.listTools(testAgentsDir = emptyDirNio.toString().toPath())

    result.tools.forEach { tool -> tool.access shouldBe ToolAccessSummary.AllAgentsFullAccess }
  }

  test("listTools() can be called without testAgentsDir parameter") {
    val result = api.listTools()

    result.tools shouldHaveSize allToolIds.size
  }
}
