package com.commonsware.knosh.app

import com.commonsware.knosh.agents.McpServerSpec
import com.commonsware.knosh.api.AddMcpResult
import com.commonsware.knosh.api.AgentListing
import com.commonsware.knosh.api.InitResult
import com.commonsware.knosh.api.KnoshApi
import com.commonsware.knosh.api.UpdateResult
import com.commonsware.knosh.api.addMcpServer
import com.commonsware.knosh.api.initKnoshConfig
import com.commonsware.knosh.common.RuntimeContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking

/**
 * Builds a suspending function that lists agents via a [KnoshApi] obtained from [apiFactory].
 *
 * @param apiFactory constructs the [KnoshApi] used to list agents, given a fresh [CoroutineScope]; defaults to the
 *   production [KnoshApi] constructor
 * @return a suspending function returning the [AgentListing]
 */
internal fun listAgentsExecutor(
  apiFactory: (CoroutineScope) -> KnoshApi = { KnoshApi(it) }
): suspend () -> AgentListing = {
  val scope = CoroutineScope(SupervisorJob())

  try {
    apiFactory(scope).use { it.listAgents() }
  } finally {
    scope.cancel()
  }
}

/**
 * Builds a function that updates bundled commands via a [KnoshApi] obtained from [apiFactory].
 *
 * @param apiFactory constructs the [KnoshApi] used to perform the update, given a fresh [CoroutineScope]; defaults to
 *   the production [KnoshApi] constructor
 * @return a function taking `installNew`, `dryRun`, and the bundled commands, returning the [UpdateResult]
 */
internal fun updateExecutor(
  apiFactory: (CoroutineScope) -> KnoshApi = { KnoshApi(it) }
): (installNew: Boolean, dryRun: Boolean, bundled: Map<String, String>) -> UpdateResult =
  { installNew, dryRun, bundled ->
    val scope = CoroutineScope(SupervisorJob())

    try {
      runBlocking { apiFactory(scope).use { api -> api.updatePrepackagedCommands(bundled, installNew, dryRun) } }
    } finally {
      scope.cancel()
    }
  }

/**
 * Builds a function that writes a default Knosh configuration file via [context].
 *
 * @param context the [RuntimeContext] used to write the config file; defaults to the production [RuntimeContext]
 * @return a function taking `global` and the bundled commands, returning the [InitResult]
 */
internal fun initExecutor(context: RuntimeContext = RuntimeContext()): (Boolean, Map<String, String>) -> InitResult =
  { global, commands ->
    initKnoshConfig(global, context, commands)
  }

/**
 * Builds a function that adds an MCP server entry to a Knosh config file via [context].
 *
 * @param context the [RuntimeContext] used to write the config file; defaults to the production [RuntimeContext]
 * @return a function taking the server name, its [McpServerSpec], `global`, and `force`, returning the [AddMcpResult]
 */
internal fun addMcpExecutor(
  context: RuntimeContext = RuntimeContext()
): (String, McpServerSpec, Boolean, Boolean) -> AddMcpResult = { name, spec, global, force ->
  addMcpServer(name, spec, global, context, force)
}
