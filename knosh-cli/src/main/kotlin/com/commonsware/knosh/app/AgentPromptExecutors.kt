package com.commonsware.knosh.app

import com.commonsware.knosh.api.KnoshApi
import kotlinx.coroutines.CoroutineScope

/**
 * Builds an [AgentPromptExecutor] that runs a prompt via a [KnoshApi] obtained from [apiFactory].
 *
 * Shared by [Prompt][com.commonsware.knosh.app.subcommands.Prompt],
 * [KDocs][com.commonsware.knosh.app.subcommands.KDocs], and [FilePromptedCommand] so the wiring lives in one place and
 * its body is reachable from tests via an injected [apiFactory].
 *
 * @param apiFactory constructs the [KnoshApi] used to run the prompt, given the run's [CoroutineScope]; defaults to the
 *   production [KnoshApi] constructor
 * @return an [AgentPromptExecutor] that opens the [KnoshApi], runs the prompt, and closes it
 */
internal fun agentPromptExecutor(apiFactory: (CoroutineScope) -> KnoshApi = { KnoshApi(it) }): AgentPromptExecutor =
  { prompt, agentId, scope, agentConfig, promptConfig, mcpTools, onMetrics, onStatus ->
    apiFactory(scope).use { api ->
      api.runPrompt(prompt, agentId, agentConfig, promptConfig, onMetrics, onStatus, mcpTools)
    }
  }
