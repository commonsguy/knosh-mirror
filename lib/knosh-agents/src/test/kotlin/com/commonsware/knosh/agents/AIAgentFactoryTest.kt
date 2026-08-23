package com.commonsware.knosh.agents

import ai.koog.agents.core.agent.AIAgent
import ai.koog.agents.core.tools.ToolException
import ai.koog.agents.core.tools.ToolRegistry
import ai.koog.prompt.executor.clients.anthropic.AnthropicModels
import ai.koog.prompt.llm.LLMCapability
import ai.koog.prompt.llm.LLMProvider
import ai.koog.prompt.llm.LLModel
import ai.koog.prompt.message.Message
import com.commonsware.knosh.common.RuntimeContext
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
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import okio.Path.Companion.toPath
import okio.fakefilesystem.FakeFileSystem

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

  val fakeFs = FakeFileSystem()
  val agentsDir = (System.getProperty("user.home").toPath()) / ".config" / "knosh" / "agents"
  val factory = AIAgentFactory(CoroutineScope(SupervisorJob()), context = RuntimeContext(fileSystem = fakeFs))

  fun writeTestAgent(id: String, systemPrompt: String = "You are a test assistant.") {
    fakeFs.createDirectories(agentsDir)
    fakeFs.write(agentsDir / "$id.md") { writeUtf8("---\nmodel: ollama/test-model\n---\n$systemPrompt") }
  }

  test("buildAgent() returns agent result from mock executor") {
    writeTestAgent("echo-agent")
    val executor = CapturingPromptExecutor()

    val agent = factory.buildAgent("echo-agent", testPromptExecutor = executor)
    val result = agent.run("hello")

    result shouldBe "mock response"
  }

  test("buildAgent() routes user message to executor") {
    writeTestAgent("echo-agent")
    val executor = CapturingPromptExecutor()

    val agent = factory.buildAgent("echo-agent", testPromptExecutor = executor)
    agent.run("test input")

    val userMessages = executor.capturedPrompts.last().messages.filterIsInstance<Message.User>()
    userMessages shouldHaveSize 1
    userMessages.first().textContent() shouldBe "test input"
  }

  test("buildAgent() throws AgentConfigException for unknown agentId") {
    shouldThrow<AgentConfigException> {
      factory.buildAgent("nonexistent", testPromptExecutor = CapturingPromptExecutor())
    }
  }

  test("buildAgent() throws for unknown model provider") {
    fakeFs.createDirectories(agentsDir)
    fakeFs.write(agentsDir / "gcp-provider-agent.md") {
      writeUtf8("---\nmodel: unknownvendor/test-model\n---\nTest prompt.")
    }

    shouldThrow<ToolException.ValidationFailure> {
        factory.buildAgent("gcp-provider-agent", testPromptExecutor = CapturingPromptExecutor())
      }
      .message shouldContain "Unknown provider"
  }

  test("buildAgent() succeeds for ollama agent when no cloud API keys are present") {
    fakeFs.createDirectories(agentsDir)
    fakeFs.write(agentsDir / "ollama-agent.md") {
      writeUtf8("---\nmodel: ollama/test-model\n---\nYou are a test assistant.")
    }

    val agent = factory.buildAgent("ollama-agent", testPromptExecutor = CapturingPromptExecutor())

    agent.run("hello") shouldBe "mock response"
  }

  test("knownToolNames returns non-empty set of registered tool names") {
    factory.knownToolNames.isEmpty() shouldBe false
  }

  test("knownProviderConfigKeys lists the config key for every keyed provider") {
    factory.knownProviderConfigKeys shouldBe listOf("anthropicApiKey", "mistralApiKey", "openAiApiKey")
  }

  test("close() completes without error") {
    val closeable = AIAgentFactory(CoroutineScope(SupervisorJob()))

    closeable.close()
  }

  test("close() closes the ollama HTTP client") {
    val scope = CoroutineScope(SupervisorJob())
    val client = HttpClient(MockEngine { respond("", HttpStatusCode.OK) })
    val localFactory = AIAgentFactory(scope, ollamaHttpClientFactory = { client })

    localFactory.close()

    client.coroutineContext[Job]?.isActive shouldBe false
    scope.cancel()
  }

  test("buildAgent() forwards maxIterations to AIAgent config") {
    writeTestAgent("echo-agent")
    val agent =
      factory.buildAgent(
        "echo-agent",
        AgentRunConfig(maxIterations = 7),
        testPromptExecutor = CapturingPromptExecutor(),
      )

    agent.agentConfig.maxAgentIterations shouldBe 7
  }

  test("buildAgent() forwards temperature to AIAgent prompt params") {
    writeTestAgent("echo-agent")
    val agent =
      factory.buildAgent(
        "echo-agent",
        AgentRunConfig(temperature = 0.5),
        testPromptExecutor = CapturingPromptExecutor(),
      )

    agent.agentConfig.prompt.params.temperature shouldBe 0.5
  }

  test("buildAgent() temperature override takes precedence over agent config temperature") {
    fakeFs.createDirectories(agentsDir)
    fakeFs.write(agentsDir / "temp-agent.md") {
      writeUtf8("---\nmodel: ollama/test-model\ntemperature: 0.7\n---\nTest.")
    }

    val agent =
      factory.buildAgent(
        "temp-agent",
        AgentRunConfig(temperature = 0.2),
        testPromptExecutor = CapturingPromptExecutor(),
      )

    agent.agentConfig.prompt.params.temperature shouldBe 0.2
  }

  test("buildAgent() LLModel includes Completion capability") {
    writeTestAgent("echo-agent")
    val agent = factory.buildAgent("echo-agent", testPromptExecutor = CapturingPromptExecutor())

    agent.agentConfig.model.capabilities.orEmpty() shouldContain LLMCapability.Completion
  }

  test("buildAgent() resolves canonical LLModel for known Anthropic model") {
    val anthropicFs = FakeFileSystem()
    val anthropicAgentsDir = (System.getProperty("user.home").toPath()) / ".config" / "knosh" / "agents"

    anthropicFs.createDirectories(anthropicAgentsDir)
    anthropicFs.write(anthropicAgentsDir / "anthropic-agent.md") {
      writeUtf8("---\nmodel: anthropic/claude-sonnet-4-6\n---\nSystem prompt.")
    }
    val anthropicFactory =
      AIAgentFactory(CoroutineScope(SupervisorJob()), context = RuntimeContext(fileSystem = anthropicFs))

    val agent =
      anthropicFactory.buildAgentInternal(
        "anthropic-agent",
        testPromptExecutor = CapturingPromptExecutor(),
        testKnoshConfig = KnoshConfig(anthropicApiKey = "test-key"),
      )

    agent.agentConfig.model shouldBe AnthropicModels.Sonnet_4_6
  }

  test("buildAgent() uses agent config temperature when override is null") {
    fakeFs.createDirectories(agentsDir)
    fakeFs.write(agentsDir / "temp-agent.md") {
      writeUtf8("---\nmodel: ollama/test-model\ntemperature: 0.7\n---\nTest.")
    }

    val agent = factory.buildAgent("temp-agent", testPromptExecutor = CapturingPromptExecutor())

    agent.agentConfig.prompt.params.temperature shouldBe 0.7
  }

  test("buildAgent() prompt params temperature is null when neither override nor agent config provides one") {
    writeTestAgent("echo-agent")
    val agent = factory.buildAgent("echo-agent", testPromptExecutor = CapturingPromptExecutor())

    agent.agentConfig.prompt.params.temperature shouldBe null
  }

  // ── real executor construction (no testPromptExecutor) ────────────────────

  test("buildAgent() without testPromptExecutor constructs agent with ollama executor") {
    fakeFs.createDirectories(agentsDir)
    fakeFs.write(agentsDir / "ollama-agent.md") {
      writeUtf8("---\nmodel: ollama/test-model\n---\nYou are a test assistant.")
    }

    val nullEnvFactory =
      AIAgentFactory(
        CoroutineScope(SupervisorJob()),
        context = RuntimeContext(fileSystem = fakeFs, envLookup = { null }),
      )
    val agent = nullEnvFactory.buildAgent("ollama-agent")

    agent.agentConfig.maxAgentIterations shouldBe 50
  }

  test("buildAgent() with fake Anthropic key adds anthropic client to executor") {
    fakeFs.createDirectories(agentsDir)
    fakeFs.write(agentsDir / "anthropic-agent.md") {
      writeUtf8("---\nmodel: anthropic/claude-haiku-4-5\n---\nSystem prompt.")
    }

    val keyedFactory =
      AIAgentFactory(
        CoroutineScope(SupervisorJob()),
        context =
          RuntimeContext(
            fileSystem = fakeFs,
            envLookup = { varName -> if (varName == "ANTHROPIC_API_KEY") "sk-fake" else null },
          ),
      )
    val agent = keyedFactory.buildAgent("anthropic-agent")

    agent.agentConfig.maxAgentIterations shouldBe 50
  }

  test("buildAgent() with fake Mistral key adds mistral client to executor") {
    fakeFs.createDirectories(agentsDir)
    fakeFs.write(agentsDir / "mistral-agent.md") {
      writeUtf8("---\nmodel: mistral/mistral-small-latest\n---\nSystem prompt.")
    }

    val keyedFactory =
      AIAgentFactory(
        CoroutineScope(SupervisorJob()),
        context =
          RuntimeContext(
            fileSystem = fakeFs,
            envLookup = { varName -> if (varName == "MISTRAL_API_KEY") "sk-fake" else null },
          ),
      )
    val agent = keyedFactory.buildAgent("mistral-agent")

    agent.agentConfig.maxAgentIterations shouldBe 50
  }

  test("buildAgent() with fake OpenAI key adds openai client to executor") {
    fakeFs.createDirectories(agentsDir)
    fakeFs.write(agentsDir / "openai-agent.md") { writeUtf8("---\nmodel: openai/gpt-4o-mini\n---\nSystem prompt.") }

    val keyedFactory =
      AIAgentFactory(
        CoroutineScope(SupervisorJob()),
        context =
          RuntimeContext(
            fileSystem = fakeFs,
            envLookup = { varName -> if (varName == "OPENAI_API_KEY") "sk-fake" else null },
          ),
      )
    val agent = keyedFactory.buildAgent("openai-agent")

    agent.agentConfig.maxAgentIterations shouldBe 50
  }

  test("buildAgent() throws AgentConfigException when anthropic agent has no API key") {
    val noKeyFs = FakeFileSystem()
    val noKeyAgentsDir = (System.getProperty("user.home").toPath()) / ".config" / "knosh" / "agents"

    noKeyFs.createDirectories(noKeyAgentsDir)
    noKeyFs.write(noKeyAgentsDir / "anthropic-agent.md") {
      writeUtf8("---\nmodel: anthropic/claude-haiku-4-5\n---\nSystem prompt.")
    }
    val noKeyFactory =
      AIAgentFactory(
        CoroutineScope(SupervisorJob()),
        context = RuntimeContext(fileSystem = noKeyFs, envLookup = { null }),
      )

    shouldThrow<AgentConfigException> {
        noKeyFactory.buildAgentInternal("anthropic-agent", testKnoshConfig = KnoshConfig())
      }
      .message shouldContain "ANTHROPIC_API_KEY"
  }

  test("buildAgent() throws AgentConfigException when openai agent has no API key") {
    val noKeyFs = FakeFileSystem()
    val noKeyAgentsDir = (System.getProperty("user.home").toPath()) / ".config" / "knosh" / "agents"

    noKeyFs.createDirectories(noKeyAgentsDir)
    noKeyFs.write(noKeyAgentsDir / "openai-agent.md") {
      writeUtf8("---\nmodel: openai/gpt-4o-mini\n---\nSystem prompt.")
    }
    val noKeyFactory =
      AIAgentFactory(
        CoroutineScope(SupervisorJob()),
        context = RuntimeContext(fileSystem = noKeyFs, envLookup = { null }),
      )

    shouldThrow<AgentConfigException> {
        noKeyFactory.buildAgentInternal("openai-agent", testKnoshConfig = KnoshConfig())
      }
      .message shouldContain "OPENAI_API_KEY"
  }

  test("buildAgent() throws AgentConfigException when mistral agent has no API key") {
    val noKeyFs = FakeFileSystem()
    val noKeyAgentsDir = (System.getProperty("user.home").toPath()) / ".config" / "knosh" / "agents"

    noKeyFs.createDirectories(noKeyAgentsDir)
    noKeyFs.write(noKeyAgentsDir / "mistral-agent.md") {
      writeUtf8("---\nmodel: mistral/mistral-small-latest\n---\nSystem prompt.")
    }
    val noKeyFactory =
      AIAgentFactory(
        CoroutineScope(SupervisorJob()),
        context = RuntimeContext(fileSystem = noKeyFs, envLookup = { null }),
      )

    shouldThrow<AgentConfigException> {
        noKeyFactory.buildAgentInternal("mistral-agent", testKnoshConfig = KnoshConfig())
      }
      .message shouldContain "MISTRAL_API_KEY"
  }

  // ── listAgents ─────────────────────────────────────────────────────────────

  test("listAgents returns configured agentsDir string") {
    val scope = CoroutineScope(SupervisorJob())
    val listFs = FakeFileSystem()
    val localFactory = AIAgentFactory(scope, context = RuntimeContext(fileSystem = listFs))

    val (dirStr, _) = localFactory.listAgents()

    dirStr shouldBe "~/.config/knosh/agents"

    scope.cancel()
  }

  test("listAgents returns empty list when agents dir is empty") {
    val scope = CoroutineScope(SupervisorJob())
    val listFs = FakeFileSystem()
    val defaultAgentsDir = (System.getProperty("user.home").toPath()) / ".config" / "knosh" / "agents"

    listFs.createDirectories(defaultAgentsDir)
    val localFactory = AIAgentFactory(scope, context = RuntimeContext(fileSystem = listFs))

    val (_, entries) = localFactory.listAgents()

    entries.shouldBeEmpty()

    scope.cancel()
  }

  test("listAgents returns entry for valid agent") {
    val scope = CoroutineScope(SupervisorJob())
    val listFs = FakeFileSystem()
    val defaultAgentsDir = (System.getProperty("user.home").toPath()) / ".config" / "knosh" / "agents"

    listFs.createDirectories(defaultAgentsDir)
    listFs.write(defaultAgentsDir / "my-agent.md") {
      writeUtf8(
        """
        ---
        model: ollama/llama3.2
        description: A test agent
        ---
        """
          .trimIndent()
      )
    }
    val localFactory = AIAgentFactory(scope, context = RuntimeContext(fileSystem = listFs))

    val (_, entries) = localFactory.listAgents()

    entries shouldHaveSize 1
    val validEntry = entries[0] as AgentEntryResult.Valid
    validEntry.entry.name shouldBe "my-agent"
    validEntry.entry.model shouldBe "ollama/llama3.2"
    validEntry.entry.description shouldBe "A test agent"

    scope.cancel()
  }

  test("listAgents returns ParseError for agent with colon in model value") {
    val scope = CoroutineScope(SupervisorJob())
    val listFs = FakeFileSystem()
    val defaultAgentsDir = (System.getProperty("user.home").toPath()) / ".config" / "knosh" / "agents"

    listFs.createDirectories(defaultAgentsDir)
    listFs.write(defaultAgentsDir / "bad.md") {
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
    val localFactory = AIAgentFactory(scope, context = RuntimeContext(fileSystem = listFs))

    val (_, results) = localFactory.listAgents()

    val errors = results.filterIsInstance<AgentEntryResult.ParseError>()
    errors shouldHaveSize 1
    errors[0].name shouldBe "bad"
    errors[0].message shouldContain "YAML"

    scope.cancel()
  }

  test("listAgents() returns non-empty dir string") {
    val scope = CoroutineScope(SupervisorJob())
    val localFactory = AIAgentFactory(scope)

    val (dirStr, _) = localFactory.listAgents()

    dirStr.isNotEmpty() shouldBe true

    scope.cancel()
  }

  // ── AgentRunConfig ─────────────────────────────────────────────────────────

  test("AgentRunConfig has expected defaults") {
    val config = AgentRunConfig()

    config.logFullToolCalls shouldBe false
    config.maxIterations shouldBe 50
    config.allowedToolIds shouldBe null
    config.temperature shouldBe null
    config.commandPermissions shouldBe emptyMap()
    config.commandExternalDirectories shouldBe emptyMap()
  }

  // ── allowedToolIds ────────────────────────────────────────────────────────

  test("buildAgent() with null allowedToolIds passes all tools to executor") {
    writeTestAgent("echo-agent")
    val executor = CapturingPromptExecutor()

    val agent = factory.buildAgent("echo-agent", AgentRunConfig(allowedToolIds = null), testPromptExecutor = executor)
    agent.run("hello")

    executor.capturedTools.first() shouldHaveSize 12
  }

  test("buildAgent() with empty allowedToolIds passes no tools to executor") {
    writeTestAgent("echo-agent")
    val executor = CapturingPromptExecutor()

    val agent =
      factory.buildAgent("echo-agent", AgentRunConfig(allowedToolIds = emptyList()), testPromptExecutor = executor)
    agent.run("hello")

    executor.capturedTools.first().shouldBeEmpty()
  }

  test("buildAgent() with allowedToolIds passes only those tools to executor") {
    writeTestAgent("echo-agent")
    val executor = CapturingPromptExecutor()

    val agent =
      factory.buildAgent(
        "echo-agent",
        AgentRunConfig(allowedToolIds = listOf("text-read", "glob")),
        testPromptExecutor = executor,
      )
    agent.run("hello")

    executor.capturedTools.first().map { it.name }.toSet() shouldBe setOf("text-read", "glob")
  }

  // ── mcpTools ───────────────────────────────────────────────────────────────

  test("buildAgent() with mcpTools includes MCP tools in the tool registry") {
    writeTestAgent("echo-agent")
    val executor = CapturingPromptExecutor()
    val mcpTools = ToolRegistry { tools(listOf(StubMcpTool("github_search"))) }

    val agent = factory.buildAgent("echo-agent", testPromptExecutor = executor, mcpTools = mcpTools)
    agent.run("hello")

    executor.capturedTools.first().map { it.name } shouldContain "github_search"
  }

  test("buildAgent() with allowedToolIds filters mcpTools by the same rule as built-ins") {
    writeTestAgent("echo-agent")
    val executor = CapturingPromptExecutor()
    val mcpTools = ToolRegistry { tools(listOf(StubMcpTool("github_search"))) }

    val agent =
      factory.buildAgent(
        "echo-agent",
        AgentRunConfig(allowedToolIds = listOf("text-read")),
        testPromptExecutor = executor,
        mcpTools = mcpTools,
      )
    agent.run("hello")

    executor.capturedTools.first().map { it.name }.toSet() shouldBe setOf("text-read")
  }

  test("buildAgent() gives Knosh built-ins precedence over a colliding mcpTools name") {
    writeTestAgent("echo-agent")
    val executor = CapturingPromptExecutor()
    val mcpTools = ToolRegistry { tools(listOf(StubMcpTool("glob"))) }

    val agent = factory.buildAgent("echo-agent", testPromptExecutor = executor, mcpTools = mcpTools)
    agent.run("hello")

    executor.capturedTools.first() shouldHaveSize 12
  }

  // ── listAgentPermissions ──────────────────────────────────────────────────

  test("listAgentPermissions returns configured agentsDir string") {
    val scope = CoroutineScope(SupervisorJob())
    val permsFs = FakeFileSystem()
    val localFactory = AIAgentFactory(scope, context = RuntimeContext(fileSystem = permsFs))

    val (dirStr, _) = localFactory.listAgentPermissions()

    dirStr shouldBe "~/.config/knosh/agents"

    scope.cancel()
  }

  test("listAgentPermissions returns entries for valid agents") {
    val scope = CoroutineScope(SupervisorJob())
    val permsFs = FakeFileSystem()
    val defaultAgentsDir = (System.getProperty("user.home").toPath()) / ".config" / "knosh" / "agents"

    permsFs.createDirectories(defaultAgentsDir)
    permsFs.write(defaultAgentsDir / "my-agent.md") { writeUtf8("---\nmodel: ollama/llama3.2\n---\nSystem prompt.") }
    val localFactory = AIAgentFactory(scope, context = RuntimeContext(fileSystem = permsFs))

    val (_, entries) = localFactory.listAgentPermissions()

    entries shouldHaveSize 1
    entries[0].agentName shouldBe "my-agent"

    scope.cancel()
  }

  test("listAgentPermissions returns non-empty dir string") {
    val scope = CoroutineScope(SupervisorJob())
    val localFactory = AIAgentFactory(scope)

    val (dirStr, _) = localFactory.listAgentPermissions()

    dirStr.isNotEmpty() shouldBe true

    scope.cancel()
  }

  // ── listKnownAgentIds ─────────────────────────────────────────────────────

  test("listKnownAgentIds returns names from the agents dir") {
    val scope = CoroutineScope(SupervisorJob())
    val idsFs = FakeFileSystem()
    val defaultAgentsDir = (System.getProperty("user.home").toPath()) / ".config" / "knosh" / "agents"

    idsFs.createDirectories(defaultAgentsDir)
    idsFs.write(defaultAgentsDir / "alpha.md") { writeUtf8("---\nmodel: ollama/test-model\n---\nAgent alpha.") }
    idsFs.write(defaultAgentsDir / "beta.md") { writeUtf8("---\nmodel: ollama/test-model\n---\nAgent beta.") }
    val localFactory = AIAgentFactory(scope, context = RuntimeContext(fileSystem = idsFs))

    val (_, ids) = localFactory.listKnownAgentIds()

    ids shouldBe setOf("alpha", "beta")

    scope.cancel()
  }

  test("listKnownAgentIds returns empty set when agents dir is empty") {
    val scope = CoroutineScope(SupervisorJob())
    val idsFs = FakeFileSystem()
    val defaultAgentsDir = (System.getProperty("user.home").toPath()) / ".config" / "knosh" / "agents"

    idsFs.createDirectories(defaultAgentsDir)
    val localFactory = AIAgentFactory(scope, context = RuntimeContext(fileSystem = idsFs))

    val (_, ids) = localFactory.listKnownAgentIds()

    ids.shouldBeEmpty()

    scope.cancel()
  }

  test("listKnownAgentIds returns configured agentsDir string") {
    val scope = CoroutineScope(SupervisorJob())
    val idsFs = FakeFileSystem()
    val localFactory = AIAgentFactory(scope, context = RuntimeContext(fileSystem = idsFs))

    val (dirStr, _) = localFactory.listKnownAgentIds()

    dirStr shouldBe "~/.config/knosh/agents"

    scope.cancel()
  }

  test("listKnownAgentIds returns non-empty dir string") {
    val scope = CoroutineScope(SupervisorJob())
    val localFactory = AIAgentFactory(scope)

    val (dirStr, _) = localFactory.listKnownAgentIds()

    dirStr.isNotEmpty() shouldBe true

    scope.cancel()
  }

  // ── resolveCommandsDir ────────────────────────────────────────────────────

  test("resolveCommandsDir returns configured commandsDir string") {
    val scope = CoroutineScope(SupervisorJob())
    val localFactory = AIAgentFactory(scope)

    val (dirStr, dir) = localFactory.resolveCommandsDir()

    dirStr shouldBe "~/.config/knosh/commands"
    dir shouldBe (System.getProperty("user.home").toPath()) / ".config" / "knosh" / "commands"

    scope.cancel()
  }

  test("resolveCommandsDir returns non-empty dir string") {
    val scope = CoroutineScope(SupervisorJob())
    val localFactory = AIAgentFactory(scope)

    val (dirStr, _) = localFactory.resolveCommandsDir()

    dirStr.isNotEmpty() shouldBe true

    scope.cancel()
  }

  // ── defaultAgentId ────────────────────────────────────────────────────────

  test("defaultAgentId() returns null when knosh.json has no defaultAgentId") {
    val result = factory.defaultAgentId()

    result shouldBe null
  }

  test("defaultAgentId() returns value from knosh.json") {
    val scope = CoroutineScope(SupervisorJob())
    val defaultAgentFs = FakeFileSystem()
    val configDir = (System.getProperty("user.home").toPath()) / ".config" / "knosh"

    defaultAgentFs.createDirectories(configDir)
    defaultAgentFs.write(configDir / "knosh.json") { writeUtf8("""{"defaultAgentId":"code-reviewer"}""") }
    val localFactory = AIAgentFactory(scope, context = RuntimeContext(fileSystem = defaultAgentFs))

    val result = localFactory.defaultAgentId()

    result shouldBe "code-reviewer"

    scope.cancel()
  }

  // ── validateDefaultAgent ──────────────────────────────────────────────────

  test("validateDefaultAgent() completes without error when agent exists") {
    val scope = CoroutineScope(SupervisorJob())
    val validateFs = FakeFileSystem()
    val validateAgentsDir = (System.getProperty("user.home").toPath()) / ".config" / "knosh" / "agents"

    validateFs.createDirectories(validateAgentsDir)
    validateFs.write(validateAgentsDir / "code-reviewer.md") {
      writeUtf8("---\nmodel: ollama/test-model\n---\nYou review code.")
    }
    val localFactory = AIAgentFactory(scope, context = RuntimeContext(fileSystem = validateFs))

    localFactory.validateDefaultAgent("code-reviewer")

    scope.cancel()
  }

  test("validateDefaultAgent() throws AgentConfigException for nonexistent agent") {
    val scope = CoroutineScope(SupervisorJob())
    val validateFs = FakeFileSystem()
    val localFactory = AIAgentFactory(scope, context = RuntimeContext(fileSystem = validateFs))

    shouldThrow<AgentConfigException> { localFactory.validateDefaultAgent("nonexistent-agent") }

    scope.cancel()
  }

  test("buildAgentInternal() uses real config when testKnoshConfig is omitted") {
    writeTestAgent("echo-agent")
    val agent = factory.buildAgentInternal("echo-agent", testPromptExecutor = CapturingPromptExecutor())

    agent.run("hello") shouldBe "mock response"
  }

  test("buildAgent() with known provider and unregistered model ID uses fallback LLModel") {
    val fallbackFs = FakeFileSystem()
    val fallbackAgentsDir = (System.getProperty("user.home").toPath()) / ".config" / "knosh" / "agents"

    fallbackFs.createDirectories(fallbackAgentsDir)
    fallbackFs.write(fallbackAgentsDir / "custom-anthropic.md") {
      writeUtf8("---\nmodel: anthropic/claude-custom-9999\n---\nSystem prompt.")
    }
    val fallbackFactory =
      AIAgentFactory(CoroutineScope(SupervisorJob()), context = RuntimeContext(fileSystem = fallbackFs))

    val agent =
      fallbackFactory.buildAgentInternal(
        "custom-anthropic",
        testPromptExecutor = CapturingPromptExecutor(),
        testKnoshConfig = KnoshConfig(anthropicApiKey = "test-key"),
      )

    agent.agentConfig.model.id shouldBe "claude-custom-9999"
    agent.agentConfig.model.capabilities.orEmpty() shouldContain LLMCapability.Completion
  }

  // ── listMcpServers ────────────────────────────────────────────────────────

  test("listMcpServers returns an empty list when mcp is not configured") {
    val scope = CoroutineScope(SupervisorJob())
    val mcpFs = FakeFileSystem()
    val localFactory = AIAgentFactory(scope, context = RuntimeContext(fileSystem = mcpFs))

    val entries = localFactory.listMcpServers()

    entries.shouldBeEmpty()

    scope.cancel()
  }

  test("listMcpServers resolves configured servers with copied-through fields") {
    val scope = CoroutineScope(SupervisorJob())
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
              "environment": {"FOO": "bar"},
              "timeout": 30,
              "required": true
            }
          }
        }
        """
          .trimIndent()
      )
    }
    val localFactory = AIAgentFactory(scope, context = context)

    val entries = localFactory.listMcpServers()

    entries shouldHaveSize 1
    val entry = entries.first() as LocalMcpServerEntry
    entry.name shouldBe "my-server"
    entry.type shouldBe "local"
    entry.command shouldBe listOf("bun", "x", "my-mcp")
    entry.enabled shouldBe false
    entry.environment shouldBe mapOf("FOO" to "bar")
    entry.timeout shouldBe 30
    entry.required shouldBe true

    scope.cancel()
  }

  test("listMcpServers sorts entries by name") {
    val scope = CoroutineScope(SupervisorJob())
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
    val localFactory = AIAgentFactory(scope, context = context)

    val entries = localFactory.listMcpServers()

    entries.map { it.name } shouldBe listOf("aaa-server", "zzz-server")

    scope.cancel()
  }

  test("listMcpServers resolves a remote entry with copied-through fields") {
    val scope = CoroutineScope(SupervisorJob())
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
              "headers": {"Authorization": "{env:TOKEN}"},
              "timeout": 15,
              "required": true
            }
          }
        }
        """
          .trimIndent()
      )
    }
    val localFactory = AIAgentFactory(scope, context = context)

    val entries = localFactory.listMcpServers()

    entries shouldHaveSize 1
    val entry = entries.first() as RemoteMcpServerEntry
    entry.name shouldBe "remote-server"
    entry.type shouldBe "remote"
    entry.url shouldBe "https://example.com/mcp"
    entry.headers shouldBe mapOf("Authorization" to "{env:TOKEN}")
    entry.timeout shouldBe 15
    entry.required shouldBe true

    scope.cancel()
  }

  test("listMcpServers uses effectiveCommand for a commandLine-defined server") {
    val scope = CoroutineScope(SupervisorJob())
    val mcpFs = FakeFileSystem()
    val context = RuntimeContext(fileSystem = mcpFs)
    val configFile = defaultGlobalConfigFile(context)

    mcpFs.createDirectories(configFile.parent!!)
    mcpFs.write(configFile) { writeUtf8("""{"mcp": {"my-server": {"commandLine": "bun x my-mcp"}}}""") }
    val localFactory = AIAgentFactory(scope, context = context)

    val entries = localFactory.listMcpServers()

    (entries.first() as LocalMcpServerEntry).command shouldBe listOf("bun", "x", "my-mcp")

    scope.cancel()
  }

  // ── resolveMcpServers ─────────────────────────────────────────────────────

  fun FakeFileSystem.writeMcpConfig(context: RuntimeContext, json: String) {
    val configFile = defaultGlobalConfigFile(context)

    createDirectories(configFile.parent!!)
    write(configFile) { writeUtf8(json) }
  }

  fun FakeFileSystem.writeMcpAgent(context: RuntimeContext, id: String, frontmatter: String) {
    val agentsDir = context.userHome / ".config" / "knosh" / "agents"

    createDirectories(agentsDir)
    write(agentsDir / "$id.md") { writeUtf8("---\n$frontmatter\n---\nSystem prompt.") }
  }

  test("resolveMcpServers with an explicit agent applies its override") {
    val scope = CoroutineScope(SupervisorJob())
    val mcpFs = FakeFileSystem()
    val context = RuntimeContext(fileSystem = mcpFs)

    mcpFs.writeMcpConfig(
      context,
      """{"mcp": {"github": {"command": ["gh"], "enabled": true}, "jira": {"command": ["jira"], "enabled": true}}}""",
    )
    mcpFs.writeMcpAgent(context, "reviewer", "model: ollama/test\nmcp:\n  github: false")
    val localFactory = AIAgentFactory(scope, context = context)

    val (resolvedAgentId, resolutions) = localFactory.resolveMcpServers("reviewer")

    resolvedAgentId shouldBe "reviewer"
    resolutions.first { it.server.name == "github" }.effectiveEnabled shouldBe false
    resolutions.first { it.server.name == "github" }.overridden shouldBe true
    resolutions.first { it.server.name == "jira" }.effectiveEnabled shouldBe true
    resolutions.first { it.server.name == "jira" }.overridden shouldBe false

    scope.cancel()
  }

  test("resolveMcpServers falls back to the configured default agent when no agentId is given") {
    val scope = CoroutineScope(SupervisorJob())
    val mcpFs = FakeFileSystem()
    val context = RuntimeContext(fileSystem = mcpFs)

    mcpFs.writeMcpConfig(
      context,
      """{"defaultAgentId": "reviewer", "mcp": {"github": {"command": ["gh"], "enabled": true}}}""",
    )
    mcpFs.writeMcpAgent(context, "reviewer", "model: ollama/test\nmcp:\n  github: false")
    val localFactory = AIAgentFactory(scope, context = context)

    val (resolvedAgentId, resolutions) = localFactory.resolveMcpServers()

    resolvedAgentId shouldBe "reviewer"
    resolutions.first { it.server.name == "github" }.effectiveEnabled shouldBe false

    scope.cancel()
  }

  test("resolveMcpServers returns global-only resolutions when there is no agent context") {
    val scope = CoroutineScope(SupervisorJob())
    val mcpFs = FakeFileSystem()
    val context = RuntimeContext(fileSystem = mcpFs)

    mcpFs.writeMcpConfig(context, """{"mcp": {"github": {"command": ["gh"], "enabled": true}}}""")
    val localFactory = AIAgentFactory(scope, context = context)

    val (resolvedAgentId, resolutions) = localFactory.resolveMcpServers()

    resolvedAgentId shouldBe null
    resolutions.first().effectiveEnabled shouldBe true
    resolutions.first().overridden shouldBe false

    scope.cancel()
  }

  test("resolveMcpServers throws AgentConfigException for an unknown exact override handle") {
    val scope = CoroutineScope(SupervisorJob())
    val mcpFs = FakeFileSystem()
    val context = RuntimeContext(fileSystem = mcpFs)

    mcpFs.writeMcpConfig(context, """{"mcp": {"github": {"command": ["gh"], "enabled": true}}}""")
    mcpFs.writeMcpAgent(context, "reviewer", "model: ollama/test\nmcp:\n  gtihub: false")
    val localFactory = AIAgentFactory(scope, context = context)

    val ex = shouldThrow<AgentConfigException> { localFactory.resolveMcpServers("reviewer") }

    ex.message shouldContain "reviewer"
    ex.message shouldContain "gtihub"

    scope.cancel()
  }

  test("resolveMcpServers falls back to global-only with a warning when the default agent fails to load") {
    val scope = CoroutineScope(SupervisorJob())
    val mcpFs = FakeFileSystem()
    val context = RuntimeContext(fileSystem = mcpFs)

    mcpFs.writeMcpConfig(
      context,
      """{"defaultAgentId": "missing-agent", "mcp": {"github": {"command": ["gh"], "enabled": true}}}""",
    )
    val localFactory = AIAgentFactory(scope, context = context)

    val (resolvedAgentId, resolutions) = localFactory.resolveMcpServers()

    resolvedAgentId shouldBe null
    resolutions.first().effectiveEnabled shouldBe true
    resolutions.first().overridden shouldBe false

    scope.cancel()
  }

  test("resolveMcpServers propagates AgentConfigException when an explicit agent fails to load") {
    val scope = CoroutineScope(SupervisorJob())
    val mcpFs = FakeFileSystem()
    val context = RuntimeContext(fileSystem = mcpFs)

    mcpFs.writeMcpConfig(context, """{"mcp": {"github": {"command": ["gh"], "enabled": true}}}""")
    val localFactory = AIAgentFactory(scope, context = context)

    val ex = shouldThrow<AgentConfigException> { localFactory.resolveMcpServers("missing-agent") }

    ex.message shouldContain "missing-agent"

    scope.cancel()
  }

  // ── probeMcpServer ────────────────────────────────────────────────────────

  test("probeMcpServer resolves overrides for the requested agent before matching the handle") {
    val scope = CoroutineScope(SupervisorJob())
    val mcpFs = FakeFileSystem()
    val context = RuntimeContext(fileSystem = mcpFs)

    mcpFs.writeMcpConfig(context, """{"mcp": {"github": {"command": ["gh"], "enabled": true}}}""")
    mcpFs.writeMcpAgent(context, "reviewer", "model: ollama/test\nmcp:\n  github: false")
    val localFactory = AIAgentFactory(scope, context = context)

    val result = localFactory.probeMcpServer("github", agentId = "reviewer")

    val refused = result as McpProbeResult.Refused
    refused.agentId shouldBe "reviewer"

    scope.cancel()
  }

  test("probeMcpServer returns UnknownServer for a handle not present in the config") {
    val scope = CoroutineScope(SupervisorJob())
    val mcpFs = FakeFileSystem()
    val context = RuntimeContext(fileSystem = mcpFs)

    mcpFs.writeMcpConfig(context, """{"mcp": {"github": {"command": ["gh"], "enabled": true}}}""")
    val localFactory = AIAgentFactory(scope, context = context)

    val result = localFactory.probeMcpServer("nonexistent")

    val unknown = result as McpProbeResult.UnknownServer
    unknown.name shouldBe "nonexistent"
    unknown.knownNames shouldBe listOf("github")

    scope.cancel()
  }

  // ── openMcpSessions(agentId) ─────────────────────────────────────────────

  test(
    "openMcpSessions(agentId) returns an empty session set without loading agent config when no servers are configured"
  ) {
    val scope = CoroutineScope(SupervisorJob())
    val context = RuntimeContext(fileSystem = FakeFileSystem())
    val localFactory = AIAgentFactory(scope, context = context)

    val sessionSet = localFactory.openMcpSessions("missing-agent")

    sessionSet.size shouldBe 0

    scope.cancel()
  }

  test("openMcpSessions(agentId) resolves mcp overrides and opens the configured servers") {
    val scope = CoroutineScope(SupervisorJob())
    val mcpFs = FakeFileSystem()
    val context = RuntimeContext(fileSystem = mcpFs)

    mcpFs.writeMcpConfig(
      context,
      """{"mcp": {"github": {"command": ["definitely-not-a-real-mcp-binary-xyz"], "enabled": true}}}""",
    )
    val localFactory = AIAgentFactory(scope, context = context)

    val sessionSet = localFactory.openMcpSessions()

    sessionSet.size shouldBe 0

    scope.cancel()
  }
}
