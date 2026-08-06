package com.commonsware.knosh.api

import dev.drewhamilton.poko.Poko

/**
 * A lightweight summary of a single configured MCP server.
 *
 * @property name the in-Knosh server identifier (the key under `mcp` in `knosh.json`)
 * @property type the server type, `"local"` or `"remote"`
 * @property command the server's resolved argv; empty for a remote server
 * @property enabled whether this server is active globally, per `knosh.json`
 * @property environmentCount the number of environment variables configured for this server (names and values are never
 *   exposed here); `0` for a remote server
 * @property url the remote server's URL; `null` for a local server
 * @property headerCount the number of HTTP headers configured for this server (names and values are never exposed
 *   here); `0` for a local server
 * @property timeout the server's timeout in seconds, or `null` for no configured timeout
 * @property effectiveEnabled whether this server is active for the resolved agent, after applying any per-agent `mcp:`
 *   override; equal to [enabled] when there is no agent context or no override matched
 * @property overridden whether a per-agent `mcp:` override matched this server
 */
@Poko
public class McpServerSummary(
  public val name: String,
  public val type: String,
  public val command: List<String>,
  public val enabled: Boolean,
  public val environmentCount: Int,
  public val url: String?,
  public val headerCount: Int,
  public val timeout: Int?,
  public val effectiveEnabled: Boolean,
  public val overridden: Boolean,
)

/**
 * The result of listing all MCP servers configured under `mcp` in `knosh.json`.
 *
 * @property servers the configured [McpServerSummary] values, sorted by name
 * @property agentId the resolved agent id used to compute per-agent overrides, or `null` when there was no agent
 *   context
 */
@Poko public class McpListing(public val servers: List<McpServerSummary>, public val agentId: String?)
