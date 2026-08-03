package com.commonsware.knosh.agents

import dev.drewhamilton.poko.Poko

/**
 * The resolved view of a single MCP server, either globally or for a specific agent.
 *
 * @property server the global [McpServerEntry]; [McpServerEntry.enabled] is the global `enabled` value from
 *   `knosh.json`
 * @property effectiveEnabled the enabled state to use, after applying any matching agent `mcp:` override (see
 *   [resolveEffectiveEnabled])
 * @property overridden whether an agent `mcp:` override matched this server
 */
@Poko
public class McpServerResolution(
  public val server: McpServerEntry,
  public val effectiveEnabled: Boolean,
  public val overridden: Boolean,
)
