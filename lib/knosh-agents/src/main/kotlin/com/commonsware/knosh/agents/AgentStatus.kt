package com.commonsware.knosh.agents

import dev.drewhamilton.poko.Poko

/**
 * A discrete lifecycle status emitted while an agent run is in progress.
 *
 * Instances are produced by [StatusFeature] from Koog pipeline events and forwarded to the `onStatus` callback threaded
 * through [AIAgentFactory.buildAgent]. They are intended to drive a live, human-facing progress indicator; they carry
 * no UI text, leaving label formatting to the consumer.
 */
public sealed interface AgentStatus {
  /** The agent run has started but has not yet issued its first LLM call. */
  public data object Starting : AgentStatus

  /** The agent is waiting on a model (LLM) call to complete. */
  public data object CallingModel : AgentStatus

  /**
   * The agent has begun executing a tool.
   *
   * @property toolName the name of the tool being called
   */
  @Poko public class RunningTool(public val toolName: String) : AgentStatus
}
