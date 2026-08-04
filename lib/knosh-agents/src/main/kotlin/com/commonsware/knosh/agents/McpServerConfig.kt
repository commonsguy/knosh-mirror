package com.commonsware.knosh.agents

import kotlinx.serialization.Serializable

private const val LOCAL_TYPE = "local"

/**
 * Configuration for a single local MCP server, surfaced through [KnoshConfig.mcp]. Remote servers (`type` other than
 * `"local"`) are not yet supported and are rejected at decode time.
 *
 * @property type the server type; must be `"local"` (the default) — any other value throws [IllegalArgumentException]
 * @property command the server's command as an argv list; mutually exclusive with [commandLine] — exactly one of the
 *   two must be supplied
 * @property commandLine the server's command as a single string, tokenized via [tokenizeCommandLine]; mutually
 *   exclusive with [command]
 * @property enabled whether this server is active; defaults to `true`
 * @property environment environment variables passed to the server process; defaults to empty
 * @property timeout the server's timeout in seconds, or `null` for no configured timeout; bounds server startup
 *   (spawn + handshake)
 * @property required whether a startup failure is fatal; defaults to `false`. When `false`, a server that fails to
 *   spawn, fails the handshake, or times out is reported as a warning and skipped. When `true`, such a failure aborts
 *   the command.
 */
@Serializable
internal data class McpServerConfig(
  val type: String = LOCAL_TYPE,
  val command: List<String>? = null,
  val commandLine: String? = null,
  val enabled: Boolean = true,
  val environment: Map<String, String> = emptyMap(),
  val timeout: Int? = null,
  val required: Boolean = false,
) {
  /** The resolved argv for this server, derived from [command] or a tokenized [commandLine]. */
  val effectiveCommand: List<String> = command ?: tokenizeCommandLine(commandLine.orEmpty())

  init {
    require(type == LOCAL_TYPE) { "MCP server type must be \"$LOCAL_TYPE\", got \"$type\"" }
    require(command != null || commandLine != null) { "a local MCP server must set either `command` or `commandLine`" }
    require(command == null || commandLine == null) { "set either `command` or `commandLine`, not both" }
    require(effectiveCommand.isNotEmpty()) { "a local MCP server's resolved command must not be empty" }
  }
}
