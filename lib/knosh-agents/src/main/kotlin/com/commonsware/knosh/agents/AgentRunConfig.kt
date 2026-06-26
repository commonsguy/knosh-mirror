package com.commonsware.knosh.agents

import com.commonsware.knosh.common.ToolPermission
import dev.drewhamilton.poko.Poko

/**
 * Agent-execution tuning for a single [AIAgentFactory.buildAgent] invocation.
 *
 * Groups the functional knobs that shape how an agent runs, so they can be passed as one parameter object instead of as
 * a long list of positional arguments. Test-injection seams (such as `testPromptExecutor`) are intentionally **not**
 * part of this type; they remain separate parameters on [AIAgentFactory.buildAgent].
 *
 * @property logFullToolCalls when `true`, tool arguments and results are logged without redaction; defaults to `false`
 * @property maxIterations the maximum number of LLM iterations the agent may perform; defaults to 50
 * @property allowedToolIds when `null` (the default), all tools permitted by the agent's configuration are available;
 *   when an empty list, no tools are made available regardless of agent configuration; when non-empty, only the listed
 *   tool IDs are offered to the agent — as an additional gate on top of the agent's own permission rules
 * @property temperature sampling temperature override in [0.0, 2.0]; when `null` (the default), the agent configuration
 *   file's temperature value is used; when provided, takes precedence over the agent config value
 * @property commandPermissions per-tool permission rules from a file-defined command; empty when absent
 * @property commandExternalDirectories external directory access rules from a file-defined command; empty when absent
 */
@Poko
public class AgentRunConfig(
  public val logFullToolCalls: Boolean = false,
  public val maxIterations: Int = 50,
  public val allowedToolIds: List<String>? = null,
  public val temperature: Double? = null,
  public val commandPermissions: Map<String, List<ToolPermission>> = emptyMap(),
  public val commandExternalDirectories: Map<String, Boolean> = emptyMap(),
)
