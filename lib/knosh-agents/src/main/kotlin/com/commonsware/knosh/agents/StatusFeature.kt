package com.commonsware.knosh.agents

import ai.koog.agents.core.agent.config.AIAgentConfig
import ai.koog.agents.core.agent.entity.createStorageKey
import ai.koog.agents.core.feature.AIAgentGraphFeature
import ai.koog.agents.core.feature.config.FeatureConfig
import ai.koog.agents.core.feature.pipeline.AIAgentGraphPipeline

/**
 * Koog pipeline feature that forwards discrete [AgentStatus] updates to a callback as an agent run progresses.
 *
 * Install via the `installFeatures` block in [AIAgentFactory.buildAgentInternal]:
 * ```kotlin
 * install(StatusFeature) { callback = onStatus }
 * ```
 *
 * The callback fires once per relevant lifecycle event: [AgentStatus.Starting] when the run starts,
 * [AgentStatus.CallingModel] when an LLM call begins (and again when a tool call completes), and
 * [AgentStatus.RunningTool] when a tool call begins. Unlike [MetricsFeature], this feature emits no terminal event; the
 * consumer clears its indicator when the run returns.
 *
 * @property callback the function invoked with each [AgentStatus] as the run progresses
 */
internal class StatusFeature(internal val callback: (AgentStatus) -> Unit) {
  internal fun onStarting() {
    callback(AgentStatus.Starting)
  }

  internal fun onCallingModel() {
    callback(AgentStatus.CallingModel)
  }

  internal fun onRunningTool(toolName: String) {
    callback(AgentStatus.RunningTool(toolName))
  }

  /** Configuration for [StatusFeature]. Set `callback` in the `install { }` block. */
  internal class Config : FeatureConfig() {
    internal lateinit var callback: (AgentStatus) -> Unit
  }

  internal companion object Feature : AIAgentGraphFeature<Config, StatusFeature> {
    override val key = createStorageKey<StatusFeature>("knosh-status")

    override fun createInitialConfig(agentConfig: AIAgentConfig): Config = Config()

    override fun install(config: Config, pipeline: AIAgentGraphPipeline): StatusFeature {
      val feature = StatusFeature(config.callback)

      pipeline.interceptAgentStarting(this) { _ -> feature.onStarting() }
      pipeline.interceptLLMCallStarting(this) { _ -> feature.onCallingModel() }
      pipeline.interceptToolCallStarting(this) { event -> feature.onRunningTool(event.toolName) }
      pipeline.interceptToolCallCompleted(this) { _ -> feature.onCallingModel() }

      return feature
    }
  }
}
