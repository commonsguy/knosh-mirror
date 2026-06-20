package com.commonsware.knosh.agents

import ai.koog.agents.core.agent.config.AIAgentConfig
import ai.koog.agents.core.agent.entity.createStorageKey
import ai.koog.agents.core.feature.AIAgentGraphFeature
import ai.koog.agents.core.feature.config.FeatureConfig
import ai.koog.agents.core.feature.pipeline.AIAgentGraphPipeline
import ai.koog.prompt.message.Message

/**
 * Koog pipeline feature that accumulates metrics during an agent run and fires a callback when the run completes.
 *
 * Install via the `installFeatures` block in [AIAgentFactory.buildAgentInternal]:
 * ```kotlin
 * install(MetricsFeature) { callback = onMetrics }
 * ```
 *
 * The callback fires exactly once per successful agent run, from inside `interceptAgentCompleted`. If the agent exits
 * via an exception ( `interceptAgentExecutionFailed`), the callback does not fire.
 *
 * @property callback the function invoked with the collected [AgentRunMetrics] when the agent run completes
 */
internal class MetricsFeature(internal val callback: (AgentRunMetrics) -> Unit) {
  private var inputTokens: Int? = null
  private var outputTokens: Int? = null
  private var llmCallCount: Int = 0
  private var toolCallCount: Int = 0
  private var startTimeMs: Long = 0L

  internal fun recordStart() {
    startTimeMs = System.currentTimeMillis()
  }

  internal fun onLlmCallCompleted(response: Message.Assistant?) {
    llmCallCount++
    response?.metaInfo?.let { meta ->
      meta.inputTokensCount?.let { inputTokens = (inputTokens ?: 0) + it }
      meta.outputTokensCount?.let { outputTokens = (outputTokens ?: 0) + it }
    }
  }

  internal fun onToolCallStarting() {
    toolCallCount++
  }

  internal fun fireCallback() {
    val elapsed = System.currentTimeMillis() - startTimeMs
    callback(
      AgentRunMetrics(
        inputTokens = inputTokens,
        outputTokens = outputTokens,
        llmCallCount = llmCallCount,
        toolCallCount = toolCallCount,
        elapsedMs = elapsed,
      )
    )
  }

  /** Configuration for [MetricsFeature]. Set `callback` in the `install { }` block. */
  internal class Config : FeatureConfig() {
    internal lateinit var callback: (AgentRunMetrics) -> Unit
  }

  internal companion object Feature : AIAgentGraphFeature<Config, MetricsFeature> {
    override val key = createStorageKey<MetricsFeature>("knosh-metrics")

    override fun createInitialConfig(agentConfig: AIAgentConfig): Config = Config()

    override fun install(config: Config, pipeline: AIAgentGraphPipeline): MetricsFeature {
      val feature = MetricsFeature(config.callback)

      pipeline.interceptAgentStarting(this) { _ -> feature.recordStart() }
      pipeline.interceptLLMCallCompleted(this) { event -> feature.onLlmCallCompleted(event.response) }
      pipeline.interceptToolCallStarting(this) { _ -> feature.onToolCallStarting() }
      pipeline.interceptAgentCompleted(this) { _ -> feature.fireCallback() }

      return feature
    }
  }
}
