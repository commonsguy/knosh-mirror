package com.commonsware.knosh.agents

import com.commonsware.knosh.common.globToRegex

/**
 * The result of resolving an MCP server's effective enabled state for a single agent.
 *
 * @property effectiveEnabled the enabled state to use for this agent, after applying any matching override
 * @property overridden whether an entry in the agent's `mcp:` overrides matched this server, regardless of whether the
 *   resulting value differs from the global enabled state
 */
internal data class McpEnabledResolution(val effectiveEnabled: Boolean, val overridden: Boolean)

/**
 * Resolves the effective enabled state of an MCP server named [handle] for a single agent.
 *
 * An exact key in [overrides] equal to [handle] always wins. Otherwise, among the keys in [overrides] that are globs
 * (contain `*` or `?`) and match [handle] via [globToRegex], the last one in [overrides]' iteration order wins. If no
 * entry matches, [globalEnabled] is used.
 *
 * @param handle the in-Knosh MCP server identifier to resolve
 * @param globalEnabled the server's `enabled` value from `knosh.json`
 * @param overrides the agent's `mcp:` frontmatter overrides, in YAML source order
 * @return the resolved [McpEnabledResolution]
 */
internal fun resolveEffectiveEnabled(
  handle: String,
  globalEnabled: Boolean,
  overrides: Map<String, Boolean>,
): McpEnabledResolution {
  val exact = overrides[handle]

  if (exact != null) return McpEnabledResolution(effectiveEnabled = exact, overridden = true)

  val globMatch = overrides.entries.filter { isGlob(it.key) && globToRegex(it.key).matches(handle) }.lastOrNull()

  if (globMatch != null) return McpEnabledResolution(effectiveEnabled = globMatch.value, overridden = true)

  return McpEnabledResolution(effectiveEnabled = globalEnabled, overridden = false)
}

/**
 * Validates that every exact (non-glob) key in [overrides] names a server present in [knownHandles].
 *
 * Glob keys are not validated against [knownHandles]: a glob that matches zero configured servers is not an error.
 *
 * @param agentId the agent whose `mcp:` overrides are being validated, used in the error message
 * @param overrides the agent's `mcp:` frontmatter overrides
 * @param knownHandles the set of MCP server handles configured under `mcp` in `knosh.json`
 * @throws AgentConfigException if an exact override key names no configured server
 */
internal fun validateMcpOverrideHandles(agentId: String, overrides: Map<String, Boolean>, knownHandles: Set<String>) {
  for (key in overrides.keys) {
    if (!isGlob(key) && key !in knownHandles) {
      throw AgentConfigException("Agent '$agentId' has an 'mcp' override for unknown server '$key'")
    }
  }
}

private fun isGlob(pattern: String): Boolean = pattern.any { it == '*' || it == '?' }
