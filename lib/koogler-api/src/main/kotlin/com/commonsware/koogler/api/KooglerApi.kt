package com.commonsware.koogler.api

import ai.koog.agents.core.agent.AIAgent
import com.commonsware.koogler.agents.AIAgentFactory
import com.commonsware.koogler.agents.AgentConfigException
import com.commonsware.koogler.agents.AgentEntryResult
import dev.shivathapaa.logger.api.LoggerFactory
import java.io.Closeable
import java.nio.file.Path
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers

/**
 * Main entry point for running AI agent prompts via Koog.
 *
 * @param scope the coroutine scope used for the config-loading task; must outlive this instance
 * @param dispatcher the coroutine dispatcher used for tool I/O operations
 * @param factory the [AIAgentFactory] used to build agents; defaults to a new instance backed by [scope] and
 *   [dispatcher]
 */
public class KooglerApi(
  scope: CoroutineScope,
  dispatcher: CoroutineDispatcher = Dispatchers.IO,
  private val factory: AIAgentFactory = AIAgentFactory(scope, dispatcher),
) : Closeable {
  private val logger = LoggerFactory.get("koogler.api")

  /**
   * Runs the given [prompt] through an AI agent and returns the result.
   *
   * Catches [AgentConfigException] and any other [Throwable] escaping the agent; logs them at ERROR severity and
   * returns the exception message as the result.
   *
   * @param prompt the prompt text to send to the agent
   * @param agentId the identifier of the agent configuration to use
   * @param logFullToolCalls when `true`, tool args and results are logged without redaction; defaults to `false`
   * @param maxIterations the maximum number of LLM iterations the agent may perform; defaults to 50
   * @param buildAgent a suspending function that receives the agent ID and returns a configured [AIAgent]; defaults to
   *   delegating to [factory]
   * @return the agent's response as a string, or an error message if the agent configuration is invalid or an
   *   unexpected error occurs
   */
  public suspend fun runPrompt(
    prompt: String,
    agentId: String,
    logFullToolCalls: Boolean = false,
    maxIterations: Int = 50,
    buildAgent: suspend (String) -> AIAgent<String, String> = {
      factory.buildAgent(it, logFullToolCalls = logFullToolCalls, maxIterations = maxIterations)
    },
  ): String =
    @Suppress("detekt:TooGenericExceptionCaught")
    try {
      buildAgent(agentId).run(prompt)
    } catch (e: AgentConfigException) {
      logAndReturn(e, "Unknown agent configuration error")
    } catch (t: Throwable) {
      logAndReturn(t, "Unexpected error running agent '$agentId'")
    }

  /**
   * Lists all valid, enabled agents in the configured agents directory.
   *
   * @param testAgentsDir overrides the configured directory; used in tests only; defaults to `null`
   * @return an [AgentListing] containing the directory path, the summaries of all discovered agents, and any parse
   *   errors for files whose YAML could not be decoded
   */
  public suspend fun listAgents(testAgentsDir: Path? = null): AgentListing =
    factory.listAgents(testAgentsDir).let { (dirStr, results) ->
      AgentListing(
        agentsDir = dirStr,
        agents =
          results.filterIsInstance<AgentEntryResult.Valid>().map {
            AgentSummary(name = it.entry.name, description = it.entry.description, model = it.entry.model)
          },
        errors =
          results.filterIsInstance<AgentEntryResult.ParseError>().map {
            AgentError(name = it.name, message = it.message)
          },
      )
    }

  private fun logAndReturn(t: Throwable, fallback: String): String {
    val msg = t.message ?: fallback
    logger.error(throwable = t) { msg }
    return msg
  }

  override fun close() {
    factory.close()
  }
}
