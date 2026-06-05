package com.commonsware.knosh.api

import com.commonsware.knosh.agents.AgentPermissionsEntry
import com.commonsware.knosh.common.ToolPermission
import dev.drewhamilton.poko.Poko

/**
 * A single permission rule for a tool.
 *
 * @property pattern the glob pattern matched against the path (e.g. `"*"` or a specific path)
 * @property isAllowed `true` to allow, `false` to deny
 */
@Poko public class ToolRule(public val pattern: String, public val isAllowed: Boolean)

/** The access level a specific agent has to a tool. */
public sealed interface AgentToolAccessLevel {
  /** The agent can use this tool without path-based constraints. */
  public data object FullAccess : AgentToolAccessLevel

  /** The tool is fully blocked for this agent. */
  public data object NoAccess : AgentToolAccessLevel

  /**
   * The agent has pattern-based rules restricting tool access.
   *
   * @property rules the ordered list of permission rules
   */
  @Poko public class Restricted(public val rules: List<ToolRule>) : AgentToolAccessLevel
}

/**
 * A single agent's access to a particular tool.
 *
 * @property agentName the agent identifier
 * @property access the access level this agent has
 */
@Poko public class AgentToolAccess(public val agentName: String, public val access: AgentToolAccessLevel)

/** A summary of which agents can access a particular tool. */
public sealed interface ToolAccessSummary {
  /** All loaded agents have unrestricted access — no restrictions, or an explicit allow-all. */
  public data object AllAgentsFullAccess : ToolAccessSummary

  /** All loaded agents are denied access. */
  public data object NoAgentsAccess : ToolAccessSummary

  /**
   * Agents have varying access levels.
   *
   * @property perAgent access info for each loaded agent, in the order they were loaded
   */
  @Poko public class Breakdown(public val perAgent: List<AgentToolAccess>) : ToolAccessSummary
}

/**
 * A summary of a single registered tool.
 *
 * @property id the tool identifier (e.g. `"text-read"`)
 * @property isWriteCapable whether the tool can create, modify, or delete content
 * @property access a summary of which agents can access this tool
 */
@Poko
public class ToolSummary(
  public val id: String,
  public val isWriteCapable: Boolean,
  public val access: ToolAccessSummary,
)

/**
 * The result of listing all tools registered in the application.
 *
 * @property tools tool summaries, one per registered tool, sorted by ID
 */
@Poko public class ToolListing(public val tools: List<ToolSummary>)

internal fun buildToolListing(agentPermissions: List<AgentPermissionsEntry>): ToolListing {
  val tools = allToolIds.map { toolId ->
    ToolSummary(
      id = toolId,
      isWriteCapable = toolId in writeCapableToolIds,
      access = computeAccessSummary(toolId, agentPermissions),
    )
  }
  return ToolListing(tools)
}

private fun computeAccessSummary(toolId: String, agentPermissions: List<AgentPermissionsEntry>): ToolAccessSummary {
  if (agentPermissions.isEmpty()) return ToolAccessSummary.AllAgentsFullAccess

  val perAgent = agentPermissions.map { entry ->
    AgentToolAccess(entry.agentName, computeAgentAccess(entry.toolPermissions[toolId]))
  }

  return when {
    perAgent.all { it.access == AgentToolAccessLevel.FullAccess } -> ToolAccessSummary.AllAgentsFullAccess
    perAgent.all { it.access == AgentToolAccessLevel.NoAccess } -> ToolAccessSummary.NoAgentsAccess
    else -> ToolAccessSummary.Breakdown(perAgent)
  }
}

private fun computeAgentAccess(rules: List<ToolPermission>?): AgentToolAccessLevel {
  if (rules.isNullOrEmpty()) return AgentToolAccessLevel.FullAccess

  val isSingleWildcard = rules.size == 1 && rules[0].pattern == "*"
  return if (isSingleWildcard) {
    if (rules[0].isAllowed) AgentToolAccessLevel.FullAccess else AgentToolAccessLevel.NoAccess
  } else {
    AgentToolAccessLevel.Restricted(rules.map { ToolRule(it.pattern, it.isAllowed) })
  }
}
