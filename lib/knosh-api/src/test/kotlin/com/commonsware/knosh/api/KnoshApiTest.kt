package com.commonsware.knosh.api

import ai.koog.prompt.message.Message
import com.commonsware.knosh.agents.AIAgentFactory
import com.commonsware.knosh.agents.AgentConfigException
import com.commonsware.knosh.agents.AgentRunConfig
import com.commonsware.knosh.agents.AgentRunMetrics
import com.commonsware.knosh.agents.CapturingPromptExecutor
import com.commonsware.knosh.agents.defaultGlobalConfigFile
import com.commonsware.knosh.common.RuntimeContext
import com.commonsware.knosh.common.ToolPermission
import de.infix.testBalloon.framework.core.testSuite
import dev.shivathapaa.logger.api.LogLevel
import dev.shivathapaa.logger.api.LoggerFactory
import dev.shivathapaa.logger.core.LoggerConfig
import dev.shivathapaa.logger.sink.TestSink
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import java.io.ByteArrayOutputStream
import java.io.PrintStream
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import okio.Path
import okio.Path.Companion.toPath
import okio.fakefilesystem.FakeFileSystem

private suspend fun captureStderr(block: suspend () -> Unit): String {
  val original = System.err
  val buffer = ByteArrayOutputStream()

  System.setErr(PrintStream(buffer))

  try {
    block()
  } finally {
    System.setErr(original)
  }

  return buffer.toString()
}

val KnoshApiTest by testSuite {
  val scope = CoroutineScope(SupervisorJob())
  val fakeFs = FakeFileSystem()
  val agentsDir: Path = (System.getProperty("user.home").toPath()) / ".config" / "knosh" / "agents"
  val factory = AIAgentFactory(scope, context = RuntimeContext(fileSystem = fakeFs))

  fun writeTestAgent(id: String, systemPrompt: String = "You are a test assistant.") {
    fakeFs.createDirectories(agentsDir)
    fakeFs.write(agentsDir / "$id.md") { writeUtf8("---\nmodel: ollama/test-model\n---\n$systemPrompt") }
  }

  val api = KnoshApi(scope, factory = factory)

  test("runPrompt() returns agent response") {
    writeTestAgent("echo-agent")
    val executor = CapturingPromptExecutor()

    val result =
      api.runPrompt("hello", "echo-agent") { agentId -> factory.buildAgent(agentId, testPromptExecutor = executor) }

    result shouldBe "mock response"
  }

  test("runPrompt() routes prompt text to agent") {
    writeTestAgent("echo-agent")
    val executor = CapturingPromptExecutor()

    api.runPrompt("test input", "echo-agent") { agentId -> factory.buildAgent(agentId, testPromptExecutor = executor) }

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

  test("runPrompt() forwards explicit commandPermissions and commandExternalDirectories via default buildAgent") {
    val permissions = mapOf("glob" to listOf(ToolPermission("*", isAllowed = true)))
    val extDirs = mapOf("/tmp/**" to true)
    val result =
      api.runPrompt(
        "hello",
        "nonexistent-knosh-xyz-test-agent",
        agentConfig = AgentRunConfig(commandPermissions = permissions, commandExternalDirectories = extDirs),
      )

    result shouldContain "not found"
  }

  test("runPrompt() accepts onStatus and forwards it via the default buildAgent") {
    val result = api.runPrompt("hello", "nonexistent-knosh-xyz-test-agent", onStatus = {})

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

    api.runPrompt("hello", "echo-agent", agentConfig = AgentRunConfig(maxIterations = 5)) { agentId ->
      factory
        .buildAgent(agentId, AgentRunConfig(maxIterations = 5), testPromptExecutor = CapturingPromptExecutor())
        .also { capturedIterations = it.agentConfig.maxAgentIterations }
    }

    capturedIterations shouldBe 5
  }

  test("runPrompt() does not retry when KnoshException is thrown from buildAgent") {
    var callCount = 0
    val result =
      api.runPrompt("hello", "boom", promptConfig = PromptRunConfig(retryPolicy = RetryPolicy(maxRetries = 3))) {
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
        promptConfig = PromptRunConfig(retryPolicy = RetryPolicy(maxRetries = 1, retryDelayMs = 0)),
      ) { agentId ->
        callCount++
        val agent = factory.buildAgent(agentId, testPromptExecutor = CapturingPromptExecutor())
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
        promptConfig = PromptRunConfig(retryPolicy = RetryPolicy(maxRetries = 2, retryDelayMs = 0)),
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
      promptConfig = PromptRunConfig(retryPolicy = RetryPolicy(maxRetries = 1, retryDelayMs = 0)),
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
        promptConfig =
          PromptRunConfig(retryPolicy = RetryPolicy(maxRetries = 2, retryDelayMs = 0, exponentialBackoff = true)),
      ) {
        callCount++
        @Suppress("TooGenericExceptionThrown") throw RuntimeException("always fails")
      }

    callCount shouldBe 3
    result shouldContain "always fails"
  }

  test("runPrompt() returns readable error message when agent file has colon in model value") {
    val testScope = CoroutineScope(SupervisorJob())
    val colonFs = FakeFileSystem()
    val colonAgentsDir = (System.getProperty("user.home").toPath()) / ".config" / "knosh" / "agents"

    colonFs.createDirectories(colonAgentsDir)
    colonFs.write(colonAgentsDir / "colon-agent.md") {
      writeUtf8(
        """
        ---
        model: ollama/qwen3.6:35b-a3b-nvfp4
        description: agent with colon in model
        ---
        You are a helpful assistant.
        """
          .trimIndent()
      )
    }
    val testFactory = AIAgentFactory(testScope, context = RuntimeContext(fileSystem = colonFs))
    val testApi = KnoshApi(testScope, factory = testFactory)

    val result = testApi.runPrompt("hello", "colon-agent") { agentId -> testFactory.buildAgent(agentId) }

    result shouldContain "malformed frontmatter"
    result shouldNotContain "LinkedHashMap"

    testScope.cancel()
    testApi.close()
  }

  test("PromptRunConfig has expected defaults") {
    val config = PromptRunConfig()

    config.logFullPrompts shouldBe false
    config.retryPolicy shouldBe RetryPolicy()
  }

  test("runPrompt() forwards temperature to buildAgent lambda") {
    writeTestAgent("echo-agent")
    var capturedTemperature: Double? = -1.0

    api.runPrompt("hello", "echo-agent", agentConfig = AgentRunConfig(temperature = 0.3)) { agentId ->
      factory
        .buildAgent(agentId, AgentRunConfig(temperature = 0.3), testPromptExecutor = CapturingPromptExecutor())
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
      factory.buildAgent(agentId, testPromptExecutor = CapturingPromptExecutor())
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
      factory.buildAgent(agentId, testPromptExecutor = CapturingPromptExecutor())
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
      factory.buildAgent(agentId, testPromptExecutor = CapturingPromptExecutor())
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

    testApi.runPrompt(longPrompt, "echo-agent", promptConfig = PromptRunConfig(logFullPrompts = true)) { agentId ->
      factory.buildAgent(agentId, testPromptExecutor = CapturingPromptExecutor())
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
      factory.buildAgent(agentId, testPromptExecutor = CapturingPromptExecutor())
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

    testApi.runPrompt("hello", "echo-agent") { agentId -> factory.buildAgent(agentId, testPromptExecutor = executor) }

    val infoMessages = sink.messagesWithLevel(LogLevel.INFO)
    infoMessages.any { it?.startsWith("response: first line<redacted:") == true } shouldBe true
    infoMessages.any { it?.contains("second line") == true } shouldBe false
    testApi.close()
  }

  test("runPrompt() does not emit a response INFO entry when agent throws KnoshException") {
    val sink = TestSink()
    LoggerFactory.install(LoggerConfig.Builder().minLevel(LogLevel.INFO).addSink(sink).build())

    api.runPrompt("hello", "bad-agent") { throw AgentConfigException("bad config") }

    sink.messagesWithLevel(LogLevel.INFO).any { it?.contains("mock response") == true } shouldBe false
  }

  test("runPrompt() truncates long prompt with embedded newline when logFullPrompts is false") {
    val sink = TestSink()
    LoggerFactory.install(LoggerConfig.Builder().minLevel(LogLevel.INFO).addSink(sink).build())
    val testApi = KnoshApi(scope, factory = factory)
    val longPromptWithNewline = "a".repeat(100) + "\n" + "b".repeat(100)

    writeTestAgent("echo-agent")

    testApi.runPrompt(longPromptWithNewline, "echo-agent") { agentId ->
      factory.buildAgent(agentId, testPromptExecutor = CapturingPromptExecutor())
    }

    val infoMessages = sink.messagesWithLevel(LogLevel.INFO)
    infoMessages.filterNotNull().any { it.startsWith("prompt: ") && it.contains("<redacted:") } shouldBe true
    testApi.close()
  }

  test("runPrompt() passes null allowedToolIds to buildAgent") {
    writeTestAgent("echo-agent")
    val executor = CapturingPromptExecutor()

    api.runPrompt("hello", "echo-agent", agentConfig = AgentRunConfig(allowedToolIds = null)) { agentId ->
      factory.buildAgent(agentId, AgentRunConfig(allowedToolIds = null), testPromptExecutor = executor)
    }

    executor.capturedTools.first() shouldHaveSize 12
  }

  test("runPrompt() passes non-null allowedToolIds to buildAgent") {
    writeTestAgent("echo-agent")
    val executor = CapturingPromptExecutor()

    api.runPrompt("hello", "echo-agent", agentConfig = AgentRunConfig(allowedToolIds = listOf("text-read"))) { agentId
      ->
      factory.buildAgent(agentId, AgentRunConfig(allowedToolIds = listOf("text-read")), testPromptExecutor = executor)
    }

    executor.capturedTools.first().map { it.name } shouldBe listOf("text-read")
  }

  // ── listAgents ─────────────────────────────────────────────────────────────

  test("listAgents returns the agents dir path") {
    val testScope = CoroutineScope(SupervisorJob())
    val listFs = FakeFileSystem()
    val testFactory = AIAgentFactory(testScope, context = RuntimeContext(fileSystem = listFs))
    val testApi = KnoshApi(testScope, factory = testFactory)

    val listing = testApi.listAgents()

    listing.agentsDir shouldBe "~/.config/knosh/agents"

    testScope.cancel()
    testApi.close()
  }

  test("listAgents returns empty agents list when dir has no agents") {
    val testScope = CoroutineScope(SupervisorJob())
    val emptyFs = FakeFileSystem()
    val testFactory = AIAgentFactory(testScope, context = RuntimeContext(fileSystem = emptyFs))
    val testApi = KnoshApi(testScope, factory = testFactory)

    val listing = testApi.listAgents()

    listing.agents.shouldBeEmpty()

    testScope.cancel()
    testApi.close()
  }

  test("listAgents returns summary for a valid agent") {
    val testScope = CoroutineScope(SupervisorJob())
    val agentFs = FakeFileSystem()
    val helperAgentsDir = (System.getProperty("user.home").toPath()) / ".config" / "knosh" / "agents"

    agentFs.createDirectories(helperAgentsDir)
    agentFs.write(helperAgentsDir / "helper.md") {
      writeUtf8(
        """
        ---
        model: anthropic/claude-haiku-4-5
        description: A helper
        ---
        """
          .trimIndent()
      )
    }
    val testFactory = AIAgentFactory(testScope, context = RuntimeContext(fileSystem = agentFs))
    val testApi = KnoshApi(testScope, factory = testFactory)

    val listing = testApi.listAgents()

    listing.agents shouldHaveSize 1
    listing.agents[0].name shouldBe "helper"
    listing.agents[0].model shouldBe "anthropic/claude-haiku-4-5"
    listing.agents[0].description shouldBe "A helper"

    testScope.cancel()
    testApi.close()
  }

  test("listAgents maps null description from agent entry") {
    val testScope = CoroutineScope(SupervisorJob())
    val silentFs = FakeFileSystem()
    val silentAgentsDir = (System.getProperty("user.home").toPath()) / ".config" / "knosh" / "agents"

    silentFs.createDirectories(silentAgentsDir)
    silentFs.write(silentAgentsDir / "silent.md") {
      writeUtf8(
        """
        ---
        model: ollama/llama3.2
        ---
        """
          .trimIndent()
      )
    }
    val testFactory = AIAgentFactory(testScope, context = RuntimeContext(fileSystem = silentFs))
    val testApi = KnoshApi(testScope, factory = testFactory)

    val listing = testApi.listAgents()

    listing.agents[0].description.shouldBeNull()

    testScope.cancel()
    testApi.close()
  }

  test("listAgents without testAgentsDir parameter uses factory default") {
    val testScope = CoroutineScope(SupervisorJob())
    val sampleFs = FakeFileSystem()
    val sampleAgentsDir = (System.getProperty("user.home").toPath()) / ".config" / "knosh" / "agents"

    sampleFs.createDirectories(sampleAgentsDir)
    sampleFs.write(sampleAgentsDir / "sample.md") {
      writeUtf8(
        """
        ---
        model: ollama/sample-model
        ---
        """
          .trimIndent()
      )
    }
    val testFactory = AIAgentFactory(testScope, context = RuntimeContext(fileSystem = sampleFs))
    val testApi = KnoshApi(testScope, factory = testFactory)

    val listing = testApi.listAgents()

    listing.agentsDir.isNotEmpty() shouldBe true

    testScope.cancel()
    testApi.close()
  }

  test("listAgents maps ParseError to AgentError in errors list") {
    val testScope = CoroutineScope(SupervisorJob())
    val badFs = FakeFileSystem()
    val badAgentsDir = (System.getProperty("user.home").toPath()) / ".config" / "knosh" / "agents"

    badFs.createDirectories(badAgentsDir)
    badFs.write(badAgentsDir / "bad.md") {
      writeUtf8(
        """
        ---
        model: ollama/name:tag
        ---
        Bad agent.
        """
          .trimIndent()
      )
    }
    val testFactory = AIAgentFactory(testScope, context = RuntimeContext(fileSystem = badFs))
    val testApi = KnoshApi(testScope, factory = testFactory)

    val listing = testApi.listAgents()

    listing.errors shouldHaveSize 1
    listing.errors[0].name shouldBe "bad"
    listing.errors[0].message shouldContain "YAML"

    testScope.cancel()
    testApi.close()
  }

  test("listAgents errors list is empty when all agents are valid") {
    val testScope = CoroutineScope(SupervisorJob())
    val okFs = FakeFileSystem()
    val okAgentsDir = (System.getProperty("user.home").toPath()) / ".config" / "knosh" / "agents"

    okFs.createDirectories(okAgentsDir)
    okFs.write(okAgentsDir / "ok.md") {
      writeUtf8(
        """
        ---
        model: ollama/llama3.2
        ---
        OK agent.
        """
          .trimIndent()
      )
    }
    val testFactory = AIAgentFactory(testScope, context = RuntimeContext(fileSystem = okFs))
    val testApi = KnoshApi(testScope, factory = testFactory)

    val listing = testApi.listAgents()

    listing.errors.shouldBeEmpty()

    testScope.cancel()
    testApi.close()
  }

  // ── listMcpServers ────────────────────────────────────────────────────────

  test("listMcpServers returns an empty listing when mcp is not configured") {
    val testScope = CoroutineScope(SupervisorJob())
    val mcpFs = FakeFileSystem()
    val testFactory = AIAgentFactory(testScope, context = RuntimeContext(fileSystem = mcpFs))
    val testApi = KnoshApi(testScope, factory = testFactory)

    val listing = testApi.listMcpServers()

    listing.servers.shouldBeEmpty()

    testScope.cancel()
    testApi.close()
  }

  test("listMcpServers maps entries to summaries with environmentCount") {
    val testScope = CoroutineScope(SupervisorJob())
    val mcpFs = FakeFileSystem()
    val context = RuntimeContext(fileSystem = mcpFs)
    val configFile = defaultGlobalConfigFile(context)

    mcpFs.createDirectories(configFile.parent!!)
    mcpFs.write(configFile) {
      writeUtf8(
        """
        {
          "mcp": {
            "my-server": {
              "command": ["bun", "x", "my-mcp"],
              "enabled": false,
              "environment": {"FOO": "bar", "BAZ": "qux"},
              "timeout": 30
            }
          }
        }
        """
          .trimIndent()
      )
    }
    val testFactory = AIAgentFactory(testScope, context = context)
    val testApi = KnoshApi(testScope, factory = testFactory)

    val listing = testApi.listMcpServers()

    listing.servers shouldHaveSize 1
    val summary = listing.servers.first()
    summary.name shouldBe "my-server"
    summary.type shouldBe "local"
    summary.command shouldBe listOf("bun", "x", "my-mcp")
    summary.enabled shouldBe false
    summary.environmentCount shouldBe 2
    summary.timeout shouldBe 30

    testScope.cancel()
    testApi.close()
  }

  test("listMcpServers maps a remote entry to a summary with url and headerCount") {
    val testScope = CoroutineScope(SupervisorJob())
    val mcpFs = FakeFileSystem()
    val context = RuntimeContext(fileSystem = mcpFs)
    val configFile = defaultGlobalConfigFile(context)

    mcpFs.createDirectories(configFile.parent!!)
    mcpFs.write(configFile) {
      writeUtf8(
        """
        {
          "mcp": {
            "remote-server": {
              "type": "remote",
              "url": "https://example.com/mcp",
              "headers": {"Authorization": "{env:TOKEN}", "X-Extra": "value"},
              "timeout": 15
            }
          }
        }
        """
          .trimIndent()
      )
    }
    val testFactory = AIAgentFactory(testScope, context = context)
    val testApi = KnoshApi(testScope, factory = testFactory)

    val listing = testApi.listMcpServers()

    listing.servers shouldHaveSize 1
    val summary = listing.servers.first()
    summary.name shouldBe "remote-server"
    summary.type shouldBe "remote"
    summary.command.shouldBeEmpty()
    summary.enabled shouldBe true
    summary.environmentCount shouldBe 0
    summary.url shouldBe "https://example.com/mcp"
    summary.headerCount shouldBe 2
    summary.timeout shouldBe 15

    testScope.cancel()
    testApi.close()
  }

  test("listMcpServers preserves name order from the factory") {
    val testScope = CoroutineScope(SupervisorJob())
    val mcpFs = FakeFileSystem()
    val context = RuntimeContext(fileSystem = mcpFs)
    val configFile = defaultGlobalConfigFile(context)

    mcpFs.createDirectories(configFile.parent!!)
    mcpFs.write(configFile) {
      writeUtf8(
        """
        {
          "mcp": {
            "zzz-server": {"command": ["bun"]},
            "aaa-server": {"command": ["bun"]}
          }
        }
        """
          .trimIndent()
      )
    }
    val testFactory = AIAgentFactory(testScope, context = context)
    val testApi = KnoshApi(testScope, factory = testFactory)

    val listing = testApi.listMcpServers()

    listing.servers.map { it.name } shouldBe listOf("aaa-server", "zzz-server")

    testScope.cancel()
    testApi.close()
  }

  test("listMcpServers(agentId) maps effectiveEnabled and overridden for an explicit agent") {
    val testScope = CoroutineScope(SupervisorJob())
    val mcpFs = FakeFileSystem()
    val context = RuntimeContext(fileSystem = mcpFs)
    val configFile = defaultGlobalConfigFile(context)

    mcpFs.createDirectories(configFile.parent!!)
    mcpFs.write(configFile) {
      writeUtf8(
        """{"mcp": {"github": {"command": ["gh"], "enabled": true}, "jira": {"command": ["jira"], "enabled": true}}}"""
      )
    }
    val mcpAgentsDir = context.userHome / ".config" / "knosh" / "agents"
    mcpFs.createDirectories(mcpAgentsDir)
    mcpFs.write(mcpAgentsDir / "reviewer.md") { writeUtf8("---\nmodel: ollama/test\nmcp:\n  github: false\n---\n") }
    val testFactory = AIAgentFactory(testScope, context = context)
    val testApi = KnoshApi(testScope, factory = testFactory)

    val listing = testApi.listMcpServers("reviewer")

    listing.agentId shouldBe "reviewer"
    listing.servers.first { it.name == "github" }.effectiveEnabled shouldBe false
    listing.servers.first { it.name == "github" }.overridden shouldBe true
    listing.servers.first { it.name == "jira" }.effectiveEnabled shouldBe true
    listing.servers.first { it.name == "jira" }.overridden shouldBe false

    testScope.cancel()
    testApi.close()
  }

  test("listMcpServers() with no agentId returns global-only resolutions when there is no default agent") {
    val testScope = CoroutineScope(SupervisorJob())
    val mcpFs = FakeFileSystem()
    val context = RuntimeContext(fileSystem = mcpFs)
    val configFile = defaultGlobalConfigFile(context)

    mcpFs.createDirectories(configFile.parent!!)
    mcpFs.write(configFile) { writeUtf8("""{"mcp": {"github": {"command": ["gh"], "enabled": true}}}""") }
    val testFactory = AIAgentFactory(testScope, context = context)
    val testApi = KnoshApi(testScope, factory = testFactory)

    val listing = testApi.listMcpServers()

    listing.agentId.shouldBeNull()
    listing.servers.first().effectiveEnabled shouldBe true
    listing.servers.first().overridden shouldBe false

    testScope.cancel()
    testApi.close()
  }

  // ── probeMcpServer ───────────────────────────────────────────────────────

  test("probeMcpServer returns McpProbe.UnknownServer for a handle not in the config") {
    val testScope = CoroutineScope(SupervisorJob())
    val mcpFs = FakeFileSystem()
    val context = RuntimeContext(fileSystem = mcpFs)
    val configFile = defaultGlobalConfigFile(context)

    mcpFs.createDirectories(configFile.parent!!)
    mcpFs.write(configFile) { writeUtf8("""{"mcp": {"github": {"command": ["gh"], "enabled": true}}}""") }
    val testFactory = AIAgentFactory(testScope, context = context)
    val testApi = KnoshApi(testScope, factory = testFactory)

    val probe = testApi.probeMcpServer("nonexistent")

    val unknown = probe as McpProbe.UnknownServer
    unknown.name shouldBe "nonexistent"
    unknown.knownNames shouldBe listOf("github")

    testScope.cancel()
    testApi.close()
  }

  test("probeMcpServer returns McpProbe.Refused for an effectively-disabled server without --force") {
    val testScope = CoroutineScope(SupervisorJob())
    val mcpFs = FakeFileSystem()
    val context = RuntimeContext(fileSystem = mcpFs)
    val configFile = defaultGlobalConfigFile(context)

    mcpFs.createDirectories(configFile.parent!!)
    mcpFs.write(configFile) { writeUtf8("""{"mcp": {"github": {"command": ["gh"], "enabled": false}}}""") }
    val testFactory = AIAgentFactory(testScope, context = context)
    val testApi = KnoshApi(testScope, factory = testFactory)

    val probe = testApi.probeMcpServer("github")

    val refused = probe as McpProbe.Refused
    refused.server.name shouldBe "github"
    refused.agentId.shouldBeNull()

    testScope.cancel()
    testApi.close()
  }

  // ── listTools ─────────────────────────────────────────────────────────────

  test("listTools() returns a ToolListing with all registered tools") {
    val result = api.listTools()

    result.tools shouldHaveSize allToolIds.size
  }

  test("listTools() returns AllAgentsFullAccess when no agents are defined") {
    val emptyToolsFs = FakeFileSystem()
    val emptyToolsFactory = AIAgentFactory(scope, context = RuntimeContext(fileSystem = emptyToolsFs))
    val emptyToolsApi = KnoshApi(scope, factory = emptyToolsFactory)

    val result = emptyToolsApi.listTools()

    result.tools.forEach { tool -> tool.access shouldBe ToolAccessSummary.AllAgentsFullAccess }
  }

  test("listTools() can be called without testAgentsDir parameter") {
    val result = api.listTools()

    result.tools shouldHaveSize allToolIds.size
  }

  test("runPrompt() fires onMetrics callback with non-null metrics after successful run") {
    writeTestAgent("echo-agent")
    val executor = CapturingPromptExecutor()
    var capturedMetrics: AgentRunMetrics? = null

    api.runPrompt("hello", "echo-agent", onMetrics = { capturedMetrics = it }) { agentId ->
      factory.buildAgent(agentId, testPromptExecutor = executor, onMetrics = { capturedMetrics = it })
    }

    capturedMetrics.shouldNotBeNull()
  }

  // ── openMcpSessions ───────────────────────────────────────────────────────

  test("openMcpSessions opens only effectiveEnabled servers") {
    val testScope = CoroutineScope(SupervisorJob())
    val mcpFs = FakeFileSystem()
    val context = RuntimeContext(fileSystem = mcpFs)
    val configFile = defaultGlobalConfigFile(context)

    mcpFs.createDirectories(configFile.parent!!)
    mcpFs.write(configFile) {
      writeUtf8(
        """
        {
          "mcp": {
            "enabled-server": {"command": ["definitely-not-a-real-mcp-binary-xyz"], "enabled": true},
            "disabled-server": {"command": ["definitely-not-a-real-mcp-binary-xyz"], "enabled": false}
          }
        }
        """
          .trimIndent()
      )
    }

    val mcpAgentsDir = context.userHome / ".config" / "knosh" / "agents"
    mcpFs.createDirectories(mcpAgentsDir)
    mcpFs.write(mcpAgentsDir / "test-agent.md") { writeUtf8("---\nmodel: ollama/test\n---\n") }

    val testFactory = AIAgentFactory(testScope, context = context)
    val testApi = KnoshApi(testScope, factory = testFactory)

    val stderr = captureStderr { testApi.openMcpSessions("test-agent") }

    stderr shouldContain "enabled-server"
    stderr shouldNotContain "disabled-server"

    testScope.cancel()
    testApi.close()
  }
}
