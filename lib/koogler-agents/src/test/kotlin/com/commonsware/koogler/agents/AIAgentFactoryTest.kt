package com.commonsware.koogler.agents

import ai.koog.agents.core.agent.AIAgent
import ai.koog.agents.core.tools.ToolException
import ai.koog.prompt.executor.llms.all.simpleOllamaAIExecutor
import ai.koog.prompt.llm.LLMProvider
import ai.koog.prompt.llm.LLModel
import ai.koog.prompt.message.Message
import de.infix.testBalloon.framework.core.testSuite
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.writeText
import kotlinx.coroutines.CoroutineScope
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
    shouldThrow<AgentConfigException> { requireApiKey(null, "KOOGLER_TEST_API_KEY_NONEXISTENT_XYZ", "test-provider") }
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
    val ollamaDir = Files.createTempDirectory("koogler-ollama-no-keys")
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

  // ── listAgents ─────────────────────────────────────────────────────────────

  test("listAgents returns configured agentsDir string") {
    val scope = CoroutineScope(SupervisorJob())
    val factory = AIAgentFactory(scope)
    val testDir = Files.createTempDirectory("koogler-list-test")

    val (dirStr, _) = factory.listAgents(testAgentsDir = testDir)

    // When testAgentsDir is supplied the returned dir string is its string form
    dirStr shouldBe testDir.toString()

    scope.cancel()
  }

  test("listAgents returns empty list when agents dir is empty") {
    val scope = CoroutineScope(SupervisorJob())
    val factory = AIAgentFactory(scope)
    val testDir = Files.createTempDirectory("koogler-list-empty")

    val (_, entries) = factory.listAgents(testAgentsDir = testDir)

    entries.shouldBeEmpty()

    scope.cancel()
  }

  test("listAgents returns entry for valid agent in test dir") {
    val scope = CoroutineScope(SupervisorJob())
    val factory = AIAgentFactory(scope)
    val testDir = Files.createTempDirectory("koogler-list-agent")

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
    val testDir = Files.createTempDirectory("koogler-list-error")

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
}
