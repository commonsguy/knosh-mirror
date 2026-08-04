package com.commonsware.knosh.agents

import dev.drewhamilton.poko.Poko

/**
 * A resolved local MCP server, built from a [KnoshConfig.mcp] entry.
 *
 * @property name the in-Knosh server identifier (the key under `mcp` in `knosh.json`)
 * @property type the server type; currently always `"local"`
 * @property command the server's resolved argv (from [McpServerConfig.effectiveCommand])
 * @property enabled whether this server is active
 * @property environment environment variables to pass to the server process
 * @property timeout the server's timeout in seconds, or `null` for no configured timeout
 * @property required whether a startup failure is fatal
 */
@Poko
public class McpServerEntry(
  public val name: String,
  public val type: String,
  public val command: List<String>,
  public val enabled: Boolean,
  public val environment: Map<String, String>,
  public val timeout: Int?,
  public val required: Boolean,
)
