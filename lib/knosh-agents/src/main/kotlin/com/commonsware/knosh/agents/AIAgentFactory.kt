package com.commonsware.knosh.agents

import ai.koog.agents.core.agent.AIAgent
import ai.koog.agents.core.tools.ToolRegistry
import ai.koog.agents.core.tools.fail
import ai.koog.http.client.ktor.KtorKoogHttpClient
import ai.koog.prompt.executor.clients.LLMClient
import ai.koog.prompt.executor.clients.LLModelDefinitions
import ai.koog.prompt.executor.clients.anthropic.AnthropicLLMClient
import ai.koog.prompt.executor.clients.anthropic.AnthropicModels
import ai.koog.prompt.executor.clients.mistralai.MistralAILLMClient
import ai.koog.prompt.executor.clients.mistralai.MistralAIModels
import ai.koog.prompt.executor.clients.openai.OpenAILLMClient
import ai.koog.prompt.executor.clients.openai.OpenAIModels
import ai.koog.prompt.executor.llms.MultiLLMPromptExecutor
import ai.koog.prompt.executor.model.PromptExecutor
import ai.koog.prompt.executor.ollama.client.OllamaClient
import ai.koog.prompt.llm.LLMCapability
import ai.koog.prompt.llm.LLMProvider
import ai.koog.prompt.llm.LLModel
import com.commonsware.knosh.common.RuntimeContext
import com.commonsware.knosh.common.expandHome
import io.ktor.client.HttpClient
import io.ktor.client.engine.cio.CIO
import io.ktor.client.plugins.HttpRequestRetry
import java.io.Closeable
import java.net.NoRouteToHostException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import okio.FileSystem
import okio.Path
import okio.Path.Companion.toPath

/**
 * Consolidates everything Knosh needs to know about a single LLM provider in one place: its config name, its
 * [LLMProvider] token, its registered [LLModelDefinitions] (or `null` when the provider ships no canonical model list),
 * the environment variable and [KnoshConfig] field that supply its API key (both `null` for keyless providers such as
 * Ollama), and the factory that builds its [LLMClient].
 *
 * Adding a new provider is a single entry in [AIAgentFactory]'s descriptor list plus, for keyed providers, one field on
 * [KnoshConfig]; every per-provider lookup in [AIAgentFactory] derives from that list, so the five formerly-scattered
 * sites stay consistent by construction.
 *
 * @property configName the provider name as written in an agent's `model:` frontmatter (e.g. `"anthropic"`)
 * @property provider the koog [LLMProvider] token this descriptor represents
 * @property modelDefinitions the provider's canonical model list, or `null` when it ships none (e.g. Ollama)
 * @property envVarName the environment variable that supplies the API key, or `null` for a keyless provider
 * @property configKeyName the [KnoshConfig] field name that supplies the API key, or `null` for a keyless provider
 * @property readKey reads this provider's API key from a [KnoshConfig], returning `null` when unset
 * @property createClient builds the provider's [LLMClient]; its `apiKey` argument is the resolved API key for a keyed
 *   provider and an empty string for a keyless provider (such as Ollama) that ignores it
 */
internal class ProviderDescriptor(
  val configName: String,
  val provider: LLMProvider,
  val modelDefinitions: LLModelDefinitions?,
  val envVarName: String?,
  val configKeyName: String?,
  val readKey: (KnoshConfig) -> String?,
  val createClient: (apiKey: String, knoshConfig: KnoshConfig) -> LLMClient,
)

/**
 * Resolves the canonical [LLModel] for [modelId] from [modelDefinitions].
 *
 * Returns the exact singleton instance used by the provider's LLM client (required for [AnthropicLLMClient],
 * [OpenAILLMClient], and [MistralAILLMClient] to resolve the API model string via their internal `modelVersionsMap`).
 * Falls back to constructing a minimal [LLModel] for Ollama and any unrecognized model ID.
 *
 * @param provider the LLM provider
 * @param modelId the model identifier string from the agent config (e.g. `"claude-sonnet-4-6"`)
 * @param fallbackContextLength context length to use when falling back to a constructed model
 * @param modelDefinitions the provider's registered model list, or `null` when the provider ships none
 * @return the resolved [LLModel]
 */
private fun resolveModel(
  provider: LLMProvider,
  modelId: String,
  fallbackContextLength: Long,
  modelDefinitions: LLModelDefinitions?,
): LLModel =
  modelDefinitions?.models?.find { it.id == modelId }
    ?: LLModel(
      provider = provider,
      id = modelId,
      capabilities =
        listOf(
          LLMCapability.Completion,
          LLMCapability.Temperature,
          LLMCapability.Schema.JSON.Basic,
          LLMCapability.Tools,
        ),
      contextLength = fallbackContextLength,
    )

/**
 * Resolves an API key from a config-file value or an environment variable.
 *
 * @param configValue the API key from the config file, or `null` if not set
 * @param envVarName the name of the environment variable to check as a fallback
 * @param providerName the human-readable provider name, used in error messages
 * @param configKeyNames the [KnoshConfig] field names that can supply an API key, listed in the error message so it
 *   stays correct as providers are added or renamed; defaults to an empty list
 * @param envLookup a function that reads environment variables; defaults to [System.getenv]
 * @return the resolved API key
 * @throws AgentConfigException if neither the config value nor the environment variable is set
 */
internal fun requireApiKey(
  configValue: String?,
  envVarName: String,
  providerName: String,
  configKeyNames: List<String> = emptyList(),
  envLookup: (String) -> String? = System::getenv,
): String =
  configValue
    ?: envLookup(envVarName)
    ?: throw AgentConfigException(
      "No API key found for provider '$providerName': set '$envVarName' env var or " +
        "${configKeyNames.joinToString("/") { "'$it'" }} in ~/.config/knosh/knosh.json"
    )

/**
 * Resolves an API key from a config-file value or an environment variable, returning `null` when neither source
 * provides a value.
 *
 * @param configValue the API key from the config file, or `null` if not set
 * @param envVarName the name of the environment variable to check as a fallback
 * @param envLookup a function that reads environment variables; defaults to [System.getenv]
 * @return the resolved API key, or `null` if unavailable
 */
internal fun optionalApiKey(
  configValue: String?,
  envVarName: String,
  envLookup: (String) -> String? = System::getenv,
): String? = configValue ?: envLookup(envVarName)

/**
 * Creates an [HttpClient] configured with [HttpRequestRetry] that retries on [NoRouteToHostException] with exponential
 * back-off. Used as the default [AIAgentFactory.ollamaHttpClientFactory].
 */
private fun createDefaultOllamaHttpClient(): HttpClient =
  HttpClient(CIO) {
    install(HttpRequestRetry) {
      retryOnExceptionIf(maxRetries = 5) { _, cause -> cause is NoRouteToHostException }
      exponentialDelay(base = 2.0, baseDelayMs = 500L, maxDelayMs = 16_000L, randomizationMs = 0L)
    }
  }

/**
 * Creates [AIAgent] instances configured with the full Knosh tool set.
 *
 * Reads `~/.config/knosh/knosh.json` eagerly at construction using [scope]. If the file does not exist, built-in
 * defaults are used. I/O errors or invalid JSON cause [KnoshConfigException] to propagate from [buildAgent].
 *
 * @param scope the coroutine scope used to launch the config-loading task; must outlive this factory
 * @param dispatcher the coroutine dispatcher used for tool I/O operations
 * @param ollamaHttpClientFactory factory that produces the Ktor [HttpClient] used as the base client for every
 *   [OllamaClient] created by this factory; the produced client is wrapped in [KtorKoogHttpClient.Factory] and closed
 *   when this factory is closed. Defaults to a [CIO]-backed client with [HttpRequestRetry] configured for
 *   [NoRouteToHostException].
 * @property context the [RuntimeContext] that supplies the [FileSystem] (and, in future releases, other runtime
 *   concerns); defaults to a [RuntimeContext] backed by [FileSystem.SYSTEM]
 */
@Suppress("detekt:TooManyFunctions")
public class AIAgentFactory(
  scope: CoroutineScope,
  dispatcher: CoroutineDispatcher = Dispatchers.IO,
  ollamaHttpClientFactory: () -> HttpClient = ::createDefaultOllamaHttpClient,
  public val context: RuntimeContext = RuntimeContext(),
) : Closeable {
  private val fileSystem: FileSystem
    get() = context.fileSystem

  /** The set of tool names registered in the Knosh tool set. */
  public val knownToolNames: Set<String>
    get() = toolSet.knownToolNames

  private val knoshConfigDeferred: Deferred<KnoshConfig> = scope.async {
    loadKnoshConfig(
      globalConfigFile = defaultGlobalConfigFile(context),
      localConfigFile = defaultLocalConfigFile(context),
      fileSystem = fileSystem,
      dispatcher = dispatcher,
      permissions = context.posixPermissions,
    )
  }
  private val toolSet = KnoshToolSet(dispatcher, context)
  private val ollamaBaseHttpClient: HttpClient = ollamaHttpClientFactory()
  private val ollamaHttpClientFactory: KtorKoogHttpClient.Factory =
    KtorKoogHttpClient.Factory(baseClient = ollamaBaseHttpClient)

  // The single home for per-provider knowledge. Every provider lookup below derives from this list, so adding a
  // provider is one entry here (plus, for keyed providers, one field on KnoshConfig). The keyless Ollama entry must
  // stay present so it is always added to the executor and never reaches the missing-key path.
  private val descriptors: List<ProviderDescriptor> =
    listOf(
      ProviderDescriptor(
        configName = "ollama",
        provider = LLMProvider.Ollama,
        modelDefinitions = null,
        envVarName = null,
        configKeyName = null,
        readKey = { null },
        createClient = { _, knoshConfig ->
          OllamaClient(httpClientFactory = this.ollamaHttpClientFactory, baseUrl = knoshConfig.ollamaURL)
        },
      ),
      ProviderDescriptor(
        configName = "anthropic",
        provider = LLMProvider.Anthropic,
        modelDefinitions = AnthropicModels,
        envVarName = "ANTHROPIC_API_KEY",
        configKeyName = "anthropicApiKey",
        readKey = { it.anthropicApiKey },
        createClient = { apiKey, _ -> AnthropicLLMClient(apiKey) },
      ),
      ProviderDescriptor(
        configName = "mistral",
        provider = LLMProvider.MistralAI,
        modelDefinitions = MistralAIModels,
        envVarName = "MISTRAL_API_KEY",
        configKeyName = "mistralApiKey",
        readKey = { it.mistralApiKey },
        createClient = { apiKey, _ -> MistralAILLMClient(apiKey) },
      ),
      ProviderDescriptor(
        configName = "openai",
        provider = LLMProvider.OpenAI,
        modelDefinitions = OpenAIModels,
        envVarName = "OPENAI_API_KEY",
        configKeyName = "openAiApiKey",
        readKey = { it.openAiApiKey },
        createClient = { apiKey, _ -> OpenAILLMClient(apiKey) },
      ),
    )

  /** The [KnoshConfig] field names that can supply an API key, one per keyed provider, in descriptor order. */
  internal val knownProviderConfigKeys: List<String>
    get() = descriptors.mapNotNull { it.configKeyName }

  /**
   * Builds an [AIAgent] ready to run a single prompt.
   *
   * @param agentId the identifier of the agent configuration to use
   * @param config agent-execution tuning (tool-call logging, iteration limit, tool allowlist, temperature, command
   *   permissions, external directories); defaults to [AgentRunConfig] defaults
   * @param testPromptExecutor a [PromptExecutor] to override standard one for testing; defaults to `null`
   * @param mcpTools tools discovered from connected MCP servers, namespaced by server handle; merged with the Knosh
   *   built-in tools with built-ins taking precedence on a name collision, and filtered by
   *   [AgentRunConfig.allowedToolIds] using the same rule applied to built-ins; defaults to [ToolRegistry.EMPTY]
   * @param onMetrics optional callback invoked with accumulated [AgentRunMetrics] when the run completes; `null` to
   *   disable metrics collection
   * @param onStatus optional callback invoked with each [AgentStatus] as the run progresses; `null` to disable status
   *   reporting
   * @return a configured [AIAgent] instance
   * @throws AgentConfigException if the agent configuration is invalid, uses an unknown model provider, or is missing a
   *   required API key
   * @throws KnoshConfigException if the global config file exists but cannot be read or parsed
   */
  public suspend fun buildAgent(
    agentId: String,
    config: AgentRunConfig = AgentRunConfig(),
    testPromptExecutor: PromptExecutor? = null,
    mcpTools: ToolRegistry = ToolRegistry.EMPTY,
    onMetrics: ((AgentRunMetrics) -> Unit)? = null,
    onStatus: ((AgentStatus) -> Unit)? = null,
  ): AIAgent<String, String> =
    buildAgentInternal(
      agentId = agentId,
      config = config,
      testPromptExecutor = testPromptExecutor,
      testKnoshConfig = null,
      mcpTools = mcpTools,
      onMetrics = onMetrics,
      onStatus = onStatus,
    )

  /**
   * Returns the `defaultAgentId` from the Knosh configuration, or `null` when not configured.
   *
   * @return the default agent ID string, or `null`
   * @throws KnoshConfigException if the global config file exists but cannot be read or parsed
   */
  public suspend fun defaultAgentId(): String? = knoshConfigDeferred.await().defaultAgentId

  /**
   * Validates that [agentId] names a loadable, non-disabled agent in the configured agents directory. Throws
   * [AgentConfigException] when the agent file is missing, its frontmatter is malformed, or the agent is disabled.
   *
   * @param agentId the agent ID to validate
   * @throws AgentConfigException if the agent file is not found, has no frontmatter, has invalid frontmatter, or the
   *   agent is disabled
   * @throws KnoshConfigException if the global config file exists but cannot be read or parsed
   */
  public suspend fun validateDefaultAgent(agentId: String) {
    val knoshConfig = knoshConfigDeferred.await()
    val agentsDir = expandHome(knoshConfig.agentsDir, context.userHome.toString()).toPath()

    loadAgentConfig(agentId, knownToolNames, agentsDir, fileSystem, context.userHome.toString())
  }

  @Suppress("detekt:CyclomaticComplexMethod")
  internal suspend fun buildAgentInternal(
    agentId: String,
    config: AgentRunConfig = AgentRunConfig(),
    testPromptExecutor: PromptExecutor? = null,
    testKnoshConfig: KnoshConfig? = null,
    mcpTools: ToolRegistry = ToolRegistry.EMPTY,
    onMetrics: ((AgentRunMetrics) -> Unit)? = null,
    onStatus: ((AgentStatus) -> Unit)? = null,
  ): AIAgent<String, String> {
    val knoshConfig = testKnoshConfig ?: knoshConfigDeferred.await()
    val agentsDir = expandHome(knoshConfig.agentsDir, context.userHome.toString()).toPath()
    val agentConfig =
      loadAgentConfig(agentId, toolSet.knownToolNames, agentsDir, fileSystem, context.userHome.toString())
    val descriptor =
      descriptors.find { it.configName == agentConfig.modelProvider } ?: fail("Unknown provider for agent '$agentId'")
    val promptExecutor = testPromptExecutor ?: buildMultiLLMPromptExecutor(knoshConfig, descriptor.provider)
    val knoshTools =
      toolSet.build(
        agentConfig,
        config.commandPermissions,
        config.commandExternalDirectories,
        config.logFullToolCalls,
        config.allowedToolIds,
        knoshConfig.toolLimits,
        knoshConfig.webFetch,
      )
    val allowedToolIds = config.allowedToolIds
    val effectiveMcpTools =
      if (allowedToolIds == null) mcpTools
      else ToolRegistry { tools(mcpTools.tools.filter { it.name in allowedToolIds }) }

    return AIAgent(
      promptExecutor = promptExecutor,
      llmModel =
        resolveModel(
          descriptor.provider,
          agentConfig.modelName,
          agentConfig.contextLength,
          descriptor.modelDefinitions,
        ),
      toolRegistry = knoshTools + effectiveMcpTools,
      temperature = config.temperature ?: agentConfig.temperature,
      maxIterations = config.maxIterations,
      systemPrompt =
        assembleSystemPrompt(
          listOf(agentConfig.systemPrompt) +
            loadAgentsMarkdown(
              configDir = context.userHome / ".config" / "knosh",
              workingDir = context.workingDir,
              fileSystem = fileSystem,
            )
        ),
    ) {
      if (onMetrics != null) {
        install(MetricsFeature.Feature) { callback = onMetrics }
      }

      if (onStatus != null) {
        install(StatusFeature.Feature) { callback = onStatus }
      }
    }
  }

  private fun buildMultiLLMPromptExecutor(knoshConfig: KnoshConfig, llmProvider: LLMProvider): PromptExecutor {
    val entries = descriptors.mapNotNull { descriptor ->
      val configKey = descriptor.readKey(knoshConfig)
      val envVarName = descriptor.envVarName

      if (envVarName == null) {
        descriptor.provider to descriptor.createClient("", knoshConfig)
      } else {
        optionalApiKey(configKey, envVarName, context.envLookup)?.let { apiKey ->
          descriptor.provider to descriptor.createClient(apiKey, knoshConfig)
        }
      }
    }

    if (entries.none { it.first == llmProvider }) {
      requireMissingProviderKey(llmProvider)
    }

    return MultiLLMPromptExecutor(entries.toMap())
  }

  // Reached only for a keyed provider whose key resolved to null (keyless providers are always in `entries`), so
  // requireApiKey always throws here; the null guard keeps the keyless case total without an unreachable error branch.
  private fun requireMissingProviderKey(llmProvider: LLMProvider) {
    val descriptor = descriptors.first { it.provider == llmProvider }
    val envVarName = descriptor.envVarName

    if (envVarName != null) {
      requireApiKey(null, envVarName, descriptor.configName, knownProviderConfigKeys, context.envLookup)
    }
  }

  /**
   * Lists all valid, enabled agents in the configured agents directory.
   *
   * Returns the agents directory path string (as configured, e.g. `~/.config/knosh/agents`) and a list of
   * [AgentEntryResult] values parsed from `*.md` files in that directory. Files that are disabled, missing a model, or
   * have no frontmatter are silently skipped; files with unparseable YAML are returned as
   * [AgentEntryResult.ParseError].
   *
   * @return a [Pair] of the agents directory string and the list of [AgentEntryResult] values
   */
  public suspend fun listAgents(): Pair<String, List<AgentEntryResult>> {
    val knoshConfig = knoshConfigDeferred.await()
    val agentsDirStr = knoshConfig.agentsDir
    val agentsDir = expandHome(agentsDirStr, context.userHome.toString()).toPath()

    return Pair(agentsDirStr, listAgentEntries(agentsDir, fileSystem))
  }

  /**
   * Returns the set of valid agent IDs in the configured agents directory.
   *
   * IDs are the filenames of valid `*.md` agent files (without the `.md` extension). Files that are disabled, missing a
   * model, have no frontmatter, or have unparseable YAML are excluded.
   *
   * @return a [Pair] of the agents directory string and the set of agent IDs
   */
  public suspend fun listKnownAgentIds(): Pair<String, Set<String>> {
    val knoshConfig = knoshConfigDeferred.await()
    val agentsDirStr = knoshConfig.agentsDir
    val agentsDir = expandHome(agentsDirStr, context.userHome.toString()).toPath()
    val ids =
      listAgentEntries(agentsDir, fileSystem).filterIsInstance<AgentEntryResult.Valid>().map { it.entry.name }.toSet()

    return Pair(agentsDirStr, ids)
  }

  /**
   * Resolves the commands directory from the configuration.
   *
   * @return a [Pair] of the commands directory string (as configured) and the resolved [Path]
   */
  public suspend fun resolveCommandsDir(): Pair<String, Path> {
    val knoshConfig = knoshConfigDeferred.await()
    val dirStr = knoshConfig.commandsDir
    val dir = expandHome(dirStr, context.userHome.toString()).toPath()

    return Pair(dirStr, dir)
  }

  /**
   * Lists all valid, enabled agents in the configured agents directory along with their tool permissions.
   *
   * Files that are disabled, missing a model, have no frontmatter, or have unparseable YAML are silently skipped.
   *
   * @return a [Pair] of the agents directory string and the list of [AgentPermissionsEntry] values
   */
  public suspend fun listAgentPermissions(): Pair<String, List<AgentPermissionsEntry>> {
    val knoshConfig = knoshConfigDeferred.await()
    val agentsDirStr = knoshConfig.agentsDir
    val agentsDir = expandHome(agentsDirStr, context.userHome.toString()).toPath()

    return Pair(
      agentsDirStr,
      listAgentPermissionsEntries(agentsDir, toolSet.knownToolNames, fileSystem, context.userHome.toString()),
    )
  }

  /**
   * Lists all MCP servers configured under `mcp` in the loaded configuration.
   *
   * @return the configured [McpServerEntry] values, sorted by name
   */
  public suspend fun listMcpServers(): List<McpServerEntry> {
    val knoshConfig = knoshConfigDeferred.await()

    return knoshConfig.mcp
      .map { (name, cfg) ->
        if (cfg.type == "remote") {
          RemoteMcpServerEntry(
            name = name,
            url = requireNotNull(cfg.url) { "remote MCP server '$name' has no url" },
            enabled = cfg.enabled,
            headers = cfg.headers,
            timeout = cfg.timeout,
            required = cfg.required,
          )
        } else {
          LocalMcpServerEntry(
            name = name,
            command = cfg.effectiveCommand,
            enabled = cfg.enabled,
            environment = cfg.environment,
            timeout = cfg.timeout,
            required = cfg.required,
          )
        }
      }
      .sortedBy { it.name }
  }

  /**
   * Resolves each configured MCP server's effective enabled state, per §3 of the per-agent MCP overrides design.
   *
   * When [agentId] is `null`, the configured `defaultAgentId` is used instead. If neither resolves to an agent, or if
   * [agentId] was `null` and the default agent fails to load, the global-only view is returned (a `null` resolved agent
   * id, and every server's `effectiveEnabled` equal to its global `enabled`). An explicit [agentId] that fails to load
   * propagates [AgentConfigException].
   *
   * @param agentId the agent to resolve overrides for; `null` to use the configured default agent
   * @return the resolved agent id (or `null`) paired with the [McpServerResolution] list, sorted by server name
   * @throws AgentConfigException if an explicit [agentId] fails to load, or if the resolved agent's `mcp:` overrides
   *   name an unknown server handle
   */
  public suspend fun resolveMcpServers(agentId: String? = null): Pair<String?, List<McpServerResolution>> {
    val knoshConfig = knoshConfigDeferred.await()
    val servers = listMcpServers()
    val resolvedAgentId = agentId ?: knoshConfig.defaultAgentId

    return if (resolvedAgentId == null) {
      Pair(null, servers.map { globalOnlyResolution(it) })
    } else {
      resolveMcpServersForAgent(agentId, resolvedAgentId, knoshConfig, servers)
    }
  }

  private fun resolveMcpServersForAgent(
    agentId: String?,
    resolvedAgentId: String,
    knoshConfig: KnoshConfig,
    servers: List<McpServerEntry>,
  ): Pair<String?, List<McpServerResolution>> {
    val agentsDir = expandHome(knoshConfig.agentsDir, context.userHome.toString()).toPath()
    val overrides =
      try {
        loadAgentConfig(resolvedAgentId, toolSet.knownToolNames, agentsDir, fileSystem, context.userHome.toString())
          .mcpOverrides
      } catch (e: AgentConfigException) {
        if (agentId != null) throw e

        System.err.println(
          "Warning: default agent '$resolvedAgentId' could not be loaded (${e.message}). Using global MCP config only."
        )

        null
      }

    if (overrides == null) return Pair(null, servers.map { globalOnlyResolution(it) })

    validateMcpOverrideHandles(resolvedAgentId, overrides, servers.map { it.name }.toSet())

    val resolutions = servers.map { entry ->
      val resolution = resolveEffectiveEnabled(entry.name, entry.enabled, overrides)

      McpServerResolution(entry, resolution.effectiveEnabled, resolution.overridden)
    }

    return Pair(resolvedAgentId, resolutions)
  }

  private fun globalOnlyResolution(entry: McpServerEntry) =
    McpServerResolution(entry, effectiveEnabled = entry.enabled, overridden = false)

  /**
   * Opens a live session for each MCP server resolved via [resolveMcpServers] whose effective enabled state is `true`,
   * spawning its process and completing its MCP handshake.
   *
   * When no server is configured at all, returns an empty [McpSessions] without resolving [agentId]'s `mcp:` overrides
   * — there is nothing to override, so a caller with no `mcp` config incurs no agent-config load.
   *
   * @param agentId the agent to resolve `mcp:` overrides for; `null` to use the configured default agent
   * @return the [McpSessions] of every session successfully opened
   * @throws McpServerStartupException if a `required` server fails to start
   */
  public suspend fun openMcpSessions(agentId: String? = null): McpSessions {
    if (listMcpServers().isEmpty()) {
      return openMcpSessions(emptyList(), envLookup = context.envLookup, knownToolNames = toolSet.knownToolNames)
    }

    val (_, resolutions) = resolveMcpServers(agentId)

    return openMcpSessions(resolutions, envLookup = context.envLookup, knownToolNames = toolSet.knownToolNames)
  }

  /**
   * Probes one configured MCP server: resolves it against [agentId]'s `mcp:` overrides, then — unless it is effectively
   * disabled and [force] is `false` — opens a session, discovers its tools, and closes the session.
   *
   * @param name the server handle to probe
   * @param agentId the agent to resolve `mcp:` overrides for; `null` to use the configured default agent
   * @param force probe an effectively-disabled server instead of refusing
   * @param timeoutOverrideSeconds when non-null, replaces the server's own startup timeout budget
   * @return the [McpProbeResult] for [name]
   * @throws AgentConfigException if an explicit [agentId] fails to load, or if the resolved agent's `mcp:` overrides
   *   name an unknown server handle
   */
  public suspend fun probeMcpServer(
    name: String,
    agentId: String? = null,
    force: Boolean = false,
    timeoutOverrideSeconds: Int? = null,
  ): McpProbeResult {
    val (resolvedAgentId, resolutions) = resolveMcpServers(agentId)

    return probeOneMcpServer(
      name,
      resolutions,
      resolvedAgentId,
      force,
      timeoutOverrideSeconds,
      envLookup = context.envLookup,
    )
  }

  override fun close() {
    toolSet.close()
    ollamaBaseHttpClient.close()
  }
}
