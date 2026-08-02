package com.commonsware.knosh.api

import dev.drewhamilton.poko.Poko

/**
 * A lightweight summary of a single configured MCP server.
 *
 * @property name the in-Knosh server identifier (the key under `mcp` in `knosh.json`)
 * @property type the server type; currently always `"local"`
 * @property command the server's resolved argv
 * @property enabled whether this server is active
 * @property environmentCount the number of environment variables configured for this server (names and values are never
 *   exposed here)
 * @property timeout the server's timeout in seconds, or `null` for no configured timeout
 */
@Poko
public class McpServerSummary(
  public val name: String,
  public val type: String,
  public val command: List<String>,
  public val enabled: Boolean,
  public val environmentCount: Int,
  public val timeout: Int?,
)

/**
 * The result of listing all MCP servers configured under `mcp` in `knosh.json`.
 *
 * @property servers the configured [McpServerSummary] values, sorted by name
 */
@Poko public class McpListing(public val servers: List<McpServerSummary>)
