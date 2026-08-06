package com.commonsware.knosh.agents

import kotlinx.serialization.Serializable

private const val LOCAL_TYPE = "local"
private const val REMOTE_TYPE = "remote"

/**
 * Configuration for a single MCP server, surfaced through [KnoshConfig.mcp]. A `"local"` server (the default) is
 * spawned as a child process; a `"remote"` server is reached over MCP Streamable HTTP. Any other `type` is rejected at
 * decode time.
 *
 * @property type the server type; `"local"` (the default) or `"remote"` — any other value throws
 *   [IllegalArgumentException]
 * @property command the server's command as an argv list; local only, mutually exclusive with [commandLine] — exactly
 *   one of the two must be supplied
 * @property commandLine the server's command as a single string, tokenized via [tokenizeCommandLine]; local only,
 *   mutually exclusive with [command]
 * @property enabled whether this server is active; defaults to `true`
 * @property environment environment variables passed to the server process; local only, defaults to empty
 * @property url the remote server's URL; remote only, required and must be non-blank
 * @property headers HTTP headers sent to the remote server; remote only, defaults to empty. A value exactly equal to
 *   `{env:NAME}` is resolved from the `NAME` environment variable at connect time
 * @property timeout the server's timeout in seconds, or `null` for no configured timeout; bounds server startup
 *   (spawn/connect + handshake)
 * @property required whether a startup failure is fatal; defaults to `false`. When `false`, a server that fails to
 *   spawn/connect, fails the handshake, or times out is reported as a warning and skipped. When `true`, such a failure
 *   aborts the command.
 */
@Serializable
internal data class McpServerConfig(
  val type: String = LOCAL_TYPE,
  val command: List<String>? = null,
  val commandLine: String? = null,
  val enabled: Boolean = true,
  val environment: Map<String, String> = emptyMap(),
  val url: String? = null,
  val headers: Map<String, String> = emptyMap(),
  val timeout: Int? = null,
  val required: Boolean = false,
) {
  /** The resolved argv for this server, derived from [command] or a tokenized [commandLine]; empty for remote. */
  val effectiveCommand: List<String> =
    if (type == REMOTE_TYPE) emptyList() else command ?: tokenizeCommandLine(commandLine.orEmpty())

  init {
    require(type == LOCAL_TYPE || type == REMOTE_TYPE) {
      "MCP server type must be \"$LOCAL_TYPE\" or \"$REMOTE_TYPE\", got \"$type\""
    }

    if (type == LOCAL_TYPE) {
      require(command != null || commandLine != null) {
        "a local MCP server must set either `command` or `commandLine`"
      }
      require(command == null || commandLine == null) { "set either `command` or `commandLine`, not both" }
      require(effectiveCommand.isNotEmpty()) { "a local MCP server's resolved command must not be empty" }
      require(url == null) { "a local MCP server must not set `url`" }
      require(headers.isEmpty()) { "a local MCP server must not set `headers`" }
    } else {
      require(!url.isNullOrBlank()) { "a remote MCP server must set a non-blank `url`" }
      require(command == null) { "a remote MCP server must not set `command`" }
      require(commandLine == null) { "a remote MCP server must not set `commandLine`" }
      require(environment.isEmpty()) { "a remote MCP server must not set `environment`" }
    }
  }
}
