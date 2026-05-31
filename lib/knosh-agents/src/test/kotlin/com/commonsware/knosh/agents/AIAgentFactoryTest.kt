package com.commonsware.knosh.agents

import ai.koog.agents.core.agent.AIAgent
import ai.koog.agents.core.tools.ToolException
import ai.koog.prompt.executor.clients.anthropic.AnthropicModels
import ai.koog.prompt.llm.LLMCapability
import ai.koog.prompt.llm.LLMProvider
import ai.koog.prompt.llm.LLModel
import ai.koog.prompt.message.Message
import de.infix.testBalloon.framework.core.testSuite
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpStatusCode
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.writeText
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel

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

  test("requireApiKey throws via default System::getenv when env var is absent") {
    shouldThrow<AgentConfigException> { requireApiKey(null, "KNOSH_TEST_API_KEY_NONEXISTENT_XYZ", "test-provider") }
  }

  // ── optionalApiKey ────────────────────────────────────────────────────────

  test("optionalApiKey returns config value when present") {
    val result = optionalApiKey("sk-from-config", "UNUSED_ENV") { null }

    result shouldBe "sk-from-config"
  }

  test("optionalApiKey falls back to env var when config value is null") {
    val result = optionalApiKey(null, "MY_API_KEY") { varName -> if (varName == "MY_API_KEY") "sk-from-env" else null }

    result shouldBe "sk-from-env"
  }

  test("optionalApiKey returns null when both config and env are missing") {
    val result = optionalApiKey(null, "MISSING_KEY") { null }

    result.shouldBeNull()
  }

  test("optionalApiKey prefers config value over env var") {
    val result = optionalApiKey("sk-config", "MY_KEY") { "sk-env" }

    result shouldBe "sk-config"
  }

  test("optionalApiKey returns null via default System::getenv when env var is absent") {
    val result = optionalApiKey(null, "KNOSH_TEST_OPTIONALKEY_NONEXISTENT_XYZ")

    result.shouldBeNull()
  }

  // ── system prompt ─────────────────────────────────────────────────────────

  test("system prompt appears in agent messages") {
    val agent =
      AIAgent(
        promptExecutor = CapturingPromptExecutor(),
        llmModel =
          LLModel(provider = LLMProvider.Ollama, id = "test-model", capabilities = listOf(), contextLength = 131_072L),
        systemPrompt = "You are a helpful assistant.",
      )

    val systemMessages = agent.agentConfig.prompt.messages.filterIsInstance<Message.System>()

    systemMessages shouldHaveSize 1
    systemMessages.first().textContent() shouldBe "You are a helpful assistant."
  }

  test("agent messages contains exactly one system message when system prompt is set") {
    val agent =
      AIAgent(
        promptExecutor = CapturingPromptExecutor(),
        llmModel =
          LLModel(provider = LLMProvider.Ollama, id = "test-model", capabilities = listOf(), contextLength = 131_072L),
        systemPrompt = "Be concise.",
      )

    agent.agentConfig.prompt.messages.filterIsInstance<Message.System>() shouldHaveSize 1
  }

  // ── buildAgent() integration ──────────────────────────────────────────────

  val agentsDir: Path = Files.createTempDirectory("knosh-factory-integration-test")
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
    userMessages.first().textContent() shouldBe "test input"
  }

  test("buildAgent() throws AgentConfigException for unknown agentId") {
    shouldThrow<AgentConfigException> {
      factory.buildAgent("nonexistent", testPromptExecutor = CapturingPromptExecutor(), testAgentsDir = agentsDir)
    }
  }

  test("buildAgent() without testAgentsDir uses real agentsDir and throws for nonexistent agent") {
    shouldThrow<AgentConfigException> {
      factory.buildAgent("nonexistent-xyz-agent", testPromptExecutor = CapturingPromptExecutor())
    }
  }

  test("buildAgent() throws for unknown model provider") {
    agentsDir.resolve("gcp-provider-agent.md").writeText("---\nmodel: unknownvendor/test-model\n---\nTest prompt.")

    shouldThrow<ToolException.ValidationFailure> {
        factory.buildAgent(
          "gcp-provider-agent",
          testPromptExecutor = CapturingPromptExecutor(),
          testAgentsDir = agentsDir,
        )
      }
      .message shouldContain "Unknown provider"
  }

  test("buildAgent() succeeds for ollama agent when no cloud API keys are present") {
    val ollamaDir = Files.createTempDirectory("knosh-ollama-no-keys")
    ollamaDir.resolve("ollama-agent.md").writeText("---\nmodel: ollama/test-model\n---\nYou are a test assistant.")

    // envLookup returns null for every key — simulates no cloud credentials
    val agent =
      factory.buildAgent(
        "ollama-agent",
        testPromptExecutor = CapturingPromptExecutor(),
        testAgentsDir = ollamaDir,
        envLookup = { null },
      )

    agent.run("hello") shouldBe "mock response"
  }

  test("close() completes without error") {
    val closeable = AIAgentFactory(CoroutineScope(SupervisorJob()))

    closeable.close()
  }

  test("close() closes the ollama HTTP client") {
    val scope = CoroutineScope(SupervisorJob())
    val client = HttpClient(MockEngine { respond("", HttpStatusCode.OK) })
    val factory = AIAgentFactory(scope, ollamaHttpClientFactory = { client })

    factory.close()

    client.coroutineContext[Job]?.isActive shouldBe false
    scope.cancel()
  }

  test("buildAgent() forwards maxIterations to AIAgent config") {
    writeTestAgent("echo-agent")
    val agent =
      factory.buildAgent(
        "echo-agent",
        testPromptExecutor = CapturingPromptExecutor(),
        testAgentsDir = agentsDir,
        maxIterations = 7,
      )

    agent.agentConfig.maxAgentIterations shouldBe 7
  }

  test("buildAgent() forwards temperature to AIAgent prompt params") {
    writeTestAgent("echo-agent")
    val agent =
      factory.buildAgent(
        "echo-agent",
        testPromptExecutor = CapturingPromptExecutor(),
        testAgentsDir = agentsDir,
        temperature = 0.5,
      )

    agent.agentConfig.prompt.params.temperature shouldBe 0.5
  }

  test("buildAgent() temperature override takes precedence over agent config temperature") {
    agentsDir.resolve("temp-agent.md").writeText("---\nmodel: ollama/test-model\ntemperature: 0.7\n---\nTest.")

    val agent =
      factory.buildAgent(
        "temp-agent",
        testPromptExecutor = CapturingPromptExecutor(),
        testAgentsDir = agentsDir,
        temperature = 0.2,
      )

    agent.agentConfig.prompt.params.temperature shouldBe 0.2
  }

  test("buildAgent() LLModel includes Completion capability") {
    writeTestAgent("echo-agent")
    val agent =
      factory.buildAgent("echo-agent", testPromptExecutor = CapturingPromptExecutor(), testAgentsDir = agentsDir)

    agent.agentConfig.model.capabilities.orEmpty() shouldContain LLMCapability.Completion
  }

  test("buildAgent() resolves canonical LLModel for known Anthropic model") {
    val dir = Files.createTempDirectory("knosh-factory-anthropic-model")
    dir.resolve("anthropic-agent.md").writeText("---\nmodel: anthropic/claude-sonnet-4-6\n---\nSystem prompt.")

    val agent =
      factory.buildAgentInternal(
        "anthropic-agent",
        testPromptExecutor = CapturingPromptExecutor(),
        testAgentsDir = dir,
        testKnoshConfig = KnoshConfig(anthropicApiKey = "test-key"),
      )

    agent.agentConfig.model shouldBe AnthropicModels.Sonnet_4_6
  }

  test("buildAgent() uses agent config temperature when override is null") {
    agentsDir.resolve("temp-agent.md").writeText("---\nmodel: ollama/test-model\ntemperature: 0.7\n---\nTest.")

    val agent =
      factory.buildAgent("temp-agent", testPromptExecutor = CapturingPromptExecutor(), testAgentsDir = agentsDir)

    agent.agentConfig.prompt.params.temperature shouldBe 0.7
  }

  test("buildAgent() prompt params temperature is null when neither override nor agent config provides one") {
    writeTestAgent("echo-agent")
    val agent =
      factory.buildAgent("echo-agent", testPromptExecutor = CapturingPromptExecutor(), testAgentsDir = agentsDir)

    agent.agentConfig.prompt.params.temperature shouldBe null
  }

  // ── real executor construction (no testPromptExecutor) ────────────────────

  test("buildAgent() without testPromptExecutor constructs agent with ollama executor") {
    val dir = Files.createTempDirectory("knosh-factory-real-exec")
    dir.resolve("ollama-agent.md").writeText("---\nmodel: ollama/test-model\n---\nYou are a test assistant.")

    val agent = factory.buildAgent("ollama-agent", testAgentsDir = dir, envLookup = { null })

    agent.agentConfig.maxAgentIterations shouldBe 50
  }

  test("buildAgent() with fake Anthropic key adds anthropic client to executor") {
    val dir = Files.createTempDirectory("knosh-factory-anthropic")
    dir.resolve("anthropic-agent.md").writeText("---\nmodel: anthropic/claude-haiku-4-5\n---\nSystem prompt.")

    val agent =
      factory.buildAgent(
        "anthropic-agent",
        testAgentsDir = dir,
        envLookup = { varName -> if (varName == "ANTHROPIC_API_KEY") "sk-fake" else null },
      )

    agent.agentConfig.maxAgentIterations shouldBe 50
  }

  test("buildAgent() throws AgentConfigException when anthropic agent has no API key") {
    val dir = Files.createTempDirectory("knosh-factory-anthropic-nokey")
    dir.resolve("anthropic-agent.md").writeText("---\nmodel: anthropic/claude-haiku-4-5\n---\nSystem prompt.")

    shouldThrow<AgentConfigException> {
        factory.buildAgentInternal(
          "anthropic-agent",
          testAgentsDir = dir,
          testKnoshConfig = KnoshConfig(),
          envLookup = { null },
        )
      }
      .message shouldContain "ANTHROPIC_API_KEY"
  }

  test("buildAgent() throws AgentConfigException when openai agent has no API key") {
    val dir = Files.createTempDirectory("knosh-factory-openai-nokey")
    dir.resolve("openai-agent.md").writeText("---\nmodel: openai/gpt-4o-mini\n---\nSystem prompt.")

    shouldThrow<AgentConfigException> {
        factory.buildAgentInternal(
          "openai-agent",
          testAgentsDir = dir,
          testKnoshConfig = KnoshConfig(),
          envLookup = { null },
        )
      }
      .message shouldContain "OPENAI_API_KEY"
  }

  test("buildAgent() throws AgentConfigException when mistral agent has no API key") {
    val dir = Files.createTempDirectory("knosh-factory-mistral-nokey")
    dir.resolve("mistral-agent.md").writeText("---\nmodel: mistral/mistral-small-latest\n---\nSystem prompt.")

    shouldThrow<AgentConfigException> {
        factory.buildAgentInternal(
          "mistral-agent",
          testAgentsDir = dir,
          testKnoshConfig = KnoshConfig(),
          envLookup = { null },
        )
      }
      .message shouldContain "MISTRAL_API_KEY"
  }

  // ── listAgents ─────────────────────────────────────────────────────────────

  test("listAgents returns configured agentsDir string") {
    val scope = CoroutineScope(SupervisorJob())
    val factory = AIAgentFactory(scope)
    val testDir = Files.createTempDirectory("knosh-list-test")

    val (dirStr, _) = factory.listAgents(testAgentsDir = testDir)

    // When testAgentsDir is supplied the returned dir string is its string form
    dirStr shouldBe testDir.toString()

    scope.cancel()
  }

  test("listAgents returns empty list when agents dir is empty") {
    val scope = CoroutineScope(SupervisorJob())
    val factory = AIAgentFactory(scope)
    val testDir = Files.createTempDirectory("knosh-list-empty")

    val (_, entries) = factory.listAgents(testAgentsDir = testDir)

    entries.shouldBeEmpty()

    scope.cancel()
  }

  test("listAgents returns entry for valid agent in test dir") {
    val scope = CoroutineScope(SupervisorJob())
    val factory = AIAgentFactory(scope)
    val testDir = Files.createTempDirectory("knosh-list-agent")

    testDir
      .resolve("my-agent.md")
      .writeText(
        """
        ---
        model: ollama/llama3.2
        description: A test agent
        ---
        """
          .trimIndent()
      )

    val (_, entries) = factory.listAgents(testAgentsDir = testDir)

    entries shouldHaveSize 1
    val validEntry = entries[0] as AgentEntryResult.Valid
    validEntry.entry.name shouldBe "my-agent"
    validEntry.entry.model shouldBe "ollama/llama3.2"
    validEntry.entry.description shouldBe "A test agent"

    scope.cancel()
  }

  test("listAgents returns ParseError for agent with colon in model value") {
    val scope = CoroutineScope(SupervisorJob())
    val factory = AIAgentFactory(scope)
    val testDir = Files.createTempDirectory("knosh-list-error")

    testDir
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

    val (_, results) = factory.listAgents(testAgentsDir = testDir)

    val errors = results.filterIsInstance<AgentEntryResult.ParseError>()
    errors shouldHaveSize 1
    errors[0].name shouldBe "bad"
    errors[0].message shouldContain "YAML"

    scope.cancel()
  }

  test("listAgents() without testAgentsDir uses factory default agentsDir") {
    val scope = CoroutineScope(SupervisorJob())
    val factory = AIAgentFactory(scope)

    val (dirStr, _) = factory.listAgents()

    dirStr.isNotEmpty() shouldBe true

    scope.cancel()
  }

  // ── allowedToolIds ────────────────────────────────────────────────────────

  test("buildAgent() with null allowedToolIds passes all tools to executor") {
    writeTestAgent("echo-agent")
    val executor = CapturingPromptExecutor()

    val agent =
      factory.buildAgent("echo-agent", testPromptExecutor = executor, testAgentsDir = agentsDir, allowedToolIds = null)
    agent.run("hello")

    executor.capturedTools.first() shouldHaveSize 12
  }

  test("buildAgent() with empty allowedToolIds passes no tools to executor") {
    writeTestAgent("echo-agent")
    val executor = CapturingPromptExecutor()

    val agent =
      factory.buildAgent(
        "echo-agent",
        testPromptExecutor = executor,
        testAgentsDir = agentsDir,
        allowedToolIds = emptyList(),
      )
    agent.run("hello")

    executor.capturedTools.first().shouldBeEmpty()
  }

  test("buildAgent() with allowedToolIds passes only those tools to executor") {
    writeTestAgent("echo-agent")
    val executor = CapturingPromptExecutor()

    val agent =
      factory.buildAgent(
        "echo-agent",
        testPromptExecutor = executor,
        testAgentsDir = agentsDir,
        allowedToolIds = listOf("text-read", "glob"),
      )
    agent.run("hello")

    executor.capturedTools.first().map { it.name }.toSet() shouldBe setOf("text-read", "glob")
  }

  // ── listAgentPermissions ──────────────────────────────────────────────────

  test("listAgentPermissions returns configured agentsDir string") {
    val scope = CoroutineScope(SupervisorJob())
    val factory = AIAgentFactory(scope)
    val testDir = Files.createTempDirectory("knosh-perms-dir")

    val (dirStr, _) = factory.listAgentPermissions(testAgentsDir = testDir)

    dirStr shouldBe testDir.toString()

    scope.cancel()
  }

  test("listAgentPermissions returns entries for valid agents") {
    val scope = CoroutineScope(SupervisorJob())
    val factory = AIAgentFactory(scope)
    val testDir = Files.createTempDirectory("knosh-factory-perms")
    testDir.resolve("my-agent.md").writeText("---\nmodel: ollama/llama3.2\n---\nSystem prompt.")

    val (_, entries) = factory.listAgentPermissions(testAgentsDir = testDir)

    entries shouldHaveSize 1
    entries[0].agentName shouldBe "my-agent"

    scope.cancel()
  }

  test("listAgentPermissions without testAgentsDir uses factory default agentsDir") {
    val scope = CoroutineScope(SupervisorJob())
    val factory = AIAgentFactory(scope)

    val (dirStr, _) = factory.listAgentPermissions()

    dirStr.isNotEmpty() shouldBe true

    scope.cancel()
  }

  // ── listKnownAgentIds ─────────────────────────────────────────────────────

  test("listKnownAgentIds returns names from the agents dir") {
    val scope = CoroutineScope(SupervisorJob())
    val factory = AIAgentFactory(scope)
    val testDir = Files.createTempDirectory("knosh-known-ids")
    testDir.resolve("alpha.md").writeText("---\nmodel: ollama/test-model\n---\nAgent alpha.")
    testDir.resolve("beta.md").writeText("---\nmodel: ollama/test-model\n---\nAgent beta.")

    val (_, ids) = factory.listKnownAgentIds(testAgentsDir = testDir)

    ids shouldBe setOf("alpha", "beta")

    scope.cancel()
  }

  test("listKnownAgentIds returns empty set when agents dir is empty") {
    val scope = CoroutineScope(SupervisorJob())
    val factory = AIAgentFactory(scope)
    val testDir = Files.createTempDirectory("knosh-known-ids-empty")

    val (_, ids) = factory.listKnownAgentIds(testAgentsDir = testDir)

    ids.shouldBeEmpty()

    scope.cancel()
  }

  test("listKnownAgentIds dir string is the testDir string when testAgentsDir is provided") {
    val scope = CoroutineScope(SupervisorJob())
    val factory = AIAgentFactory(scope)
    val testDir = Files.createTempDirectory("knosh-known-ids-dir")

    val (dirStr, _) = factory.listKnownAgentIds(testAgentsDir = testDir)

    dirStr shouldBe testDir.toString()

    scope.cancel()
  }

  test("listKnownAgentIds without testAgentsDir returns non-empty dir string") {
    val scope = CoroutineScope(SupervisorJob())
    val factory = AIAgentFactory(scope)

    val (dirStr, _) = factory.listKnownAgentIds()

    dirStr.isNotEmpty() shouldBe true

    scope.cancel()
  }

  // ── resolveCommandsDir ────────────────────────────────────────────────────

  test("resolveCommandsDir dir string is testCommandsDir string when provided") {
    val scope = CoroutineScope(SupervisorJob())
    val factory = AIAgentFactory(scope)
    val testDir = Files.createTempDirectory("knosh-cmds-dir")

    val (dirStr, dir) = factory.resolveCommandsDir(testCommandsDir = testDir)

    dirStr shouldBe testDir.toString()
    dir shouldBe testDir

    scope.cancel()
  }

  test("resolveCommandsDir without testCommandsDir returns non-empty dir string") {
    val scope = CoroutineScope(SupervisorJob())
    val factory = AIAgentFactory(scope)

    val (dirStr, _) = factory.resolveCommandsDir()

    dirStr.isNotEmpty() shouldBe true

    scope.cancel()
  }

  test("buildAgent() with known provider and unregistered model ID uses fallback LLModel") {
    val dir = Files.createTempDirectory("knosh-factory-fallback-model")
    dir.resolve("custom-anthropic.md").writeText("---\nmodel: anthropic/claude-custom-9999\n---\nSystem prompt.")

    val agent =
      factory.buildAgentInternal(
        "custom-anthropic",
        testPromptExecutor = CapturingPromptExecutor(),
        testAgentsDir = dir,
        testKnoshConfig = KnoshConfig(anthropicApiKey = "test-key"),
      )

    agent.agentConfig.model.id shouldBe "claude-custom-9999"
    agent.agentConfig.model.capabilities.orEmpty() shouldContain LLMCapability.Completion
  }
}
