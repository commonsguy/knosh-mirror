package com.commonsware.knosh.agents

import dev.drewhamilton.poko.Poko

/**
 * A resolved MCP server, built from a [KnoshConfig.mcp] entry. Either a [LocalMcpServerEntry] (spawned as a child
 * process) or a [RemoteMcpServerEntry] (reached over MCP Streamable HTTP).
 *
 * @property name the in-Knosh server identifier (the key under `mcp` in `knosh.json`)
 * @property type the server type: `"local"` or `"remote"`
 * @property enabled whether this server is active
 * @property timeout the server's timeout in seconds, or `null` for no configured timeout
 * @property required whether a startup failure is fatal
 */
public sealed class McpServerEntry {
  public abstract val name: String
  public abstract val type: String
  public abstract val enabled: Boolean
  public abstract val timeout: Int?
  public abstract val required: Boolean
}

/**
 * A resolved local MCP server, spawned as a child process.
 *
 * @property name the in-Knosh server identifier (the key under `mcp` in `knosh.json`)
 * @property command the server's resolved argv (from [McpServerConfig.effectiveCommand])
 * @property enabled whether this server is active
 * @property environment environment variables to pass to the server process
 * @property timeout the server's timeout in seconds, or `null` for no configured timeout
 * @property required whether a startup failure is fatal
 */
@Poko
public class LocalMcpServerEntry(
  public override val name: String,
  public val command: List<String>,
  public override val enabled: Boolean,
  public val environment: Map<String, String>,
  public override val timeout: Int?,
  public override val required: Boolean,
) : McpServerEntry() {
  public override val type: String = "local"
}

/**
 * A resolved remote MCP server, reached over MCP Streamable HTTP.
 *
 * @property name the in-Knosh server identifier (the key under `mcp` in `knosh.json`)
 * @property url the remote server's URL
 * @property enabled whether this server is active
 * @property headers HTTP headers sent to the remote server, raw and uninterpolated (see `McpHeaderResolver`)
 * @property timeout the server's timeout in seconds, or `null` for no configured timeout
 * @property required whether a startup failure is fatal
 */
@Poko
public class RemoteMcpServerEntry(
  public override val name: String,
  public val url: String,
  public override val enabled: Boolean,
  public val headers: Map<String, String>,
  public override val timeout: Int?,
  public override val required: Boolean,
) : McpServerEntry() {
  public override val type: String = "remote"
}
