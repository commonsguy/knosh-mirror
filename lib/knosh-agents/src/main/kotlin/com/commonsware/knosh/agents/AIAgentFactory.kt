package com.commonsware.knosh.agents

import ai.koog.agents.core.agent.AIAgent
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
import com.commonsware.knosh.common.ToolPermission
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
   * @param testPromptExecutor a [PromptExecutor] to override standard one for testing; defaults to `null`
   * @param logFullToolCalls when `true`, tool args and results are logged without redaction; defaults to `false`
   * @param maxIterations the maximum number of LLM iterations the agent may perform; defaults to 50
   * @param allowedToolIds when `null`, all tools are available; when empty, no tools are available; when non-empty,
   *   only the listed tool IDs are offered to the agent; defaults to `null`
   * @param temperature sampling temperature override in [0.0, 2.0]; when `null` (the default), the agent configuration
   *   file's temperature value is used; overrides the agent config value when provided
   * @param commandPermissions per-tool permission rules from a file-defined command; empty when absent
   * @param commandExternalDirectories external directory access rules from a file-defined command; empty when absent
   * @param onMetrics optional callback invoked with accumulated [AgentRunMetrics] when the run completes; `null` to
   *   disable metrics collection
   * @param onStatus optional callback invoked with each [AgentStatus] as the run progresses; `null` to disable status
   *   reporting
   * @return a configured [AIAgent] instance
   * @throws AgentConfigException if the agent configuration is invalid, uses an unknown model provider, or is missing a
   *   required API key
   * @throws KnoshConfigException if the global config file exists but cannot be read or parsed
   */
  @Suppress("detekt:LongParameterList") // test-injection param (testPromptExecutor) cannot be
  // grouped with functional params without a circular dependency
  public suspend fun buildAgent(
    agentId: String,
    testPromptExecutor: PromptExecutor? = null,
    logFullToolCalls: Boolean = false,
    maxIterations: Int = 50,
    allowedToolIds: List<String>? = null,
    temperature: Double? = null,
    commandPermissions: Map<String, List<ToolPermission>> = emptyMap(),
    commandExternalDirectories: Map<String, Boolean> = emptyMap(),
    onMetrics: ((AgentRunMetrics) -> Unit)? = null,
    onStatus: ((AgentStatus) -> Unit)? = null,
  ): AIAgent<String, String> =
    buildAgentInternal(
      agentId = agentId,
      testPromptExecutor = testPromptExecutor,
      testKnoshConfig = null,
      logFullToolCalls = logFullToolCalls,
      maxIterations = maxIterations,
      allowedToolIds = allowedToolIds,
      temperature = temperature,
      commandPermissions = commandPermissions,
      commandExternalDirectories = commandExternalDirectories,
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

  @Suppress("detekt:LongParameterList", "detekt:CyclomaticComplexMethod")
  internal suspend fun buildAgentInternal(
    agentId: String,
    testPromptExecutor: PromptExecutor? = null,
    testKnoshConfig: KnoshConfig? = null,
    logFullToolCalls: Boolean = false,
    maxIterations: Int = 50,
    allowedToolIds: List<String>? = null,
    temperature: Double? = null,
    commandPermissions: Map<String, List<ToolPermission>> = emptyMap(),
    commandExternalDirectories: Map<String, Boolean> = emptyMap(),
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

    return AIAgent(
      promptExecutor = promptExecutor,
      llmModel =
        resolveModel(
          descriptor.provider,
          agentConfig.modelName,
          agentConfig.contextLength,
          descriptor.modelDefinitions,
        ),
      toolRegistry =
        toolSet.build(
          agentConfig,
          commandPermissions,
          commandExternalDirectories,
          logFullToolCalls,
          allowedToolIds,
          knoshConfig.toolLimits,
        ),
      temperature = temperature ?: agentConfig.temperature,
      maxIterations = maxIterations,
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

  override fun close() {
    toolSet.close()
    ollamaBaseHttpClient.close()
  }
}
