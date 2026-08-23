package com.commonsware.knosh.app.subcommands

import com.commonsware.knosh.agents.McpServerSpec
import com.commonsware.knosh.api.AddMcpResult
import com.commonsware.knosh.app.addMcpExecutor
import com.github.ajalt.clikt.command.SuspendingCliktCommand
import com.github.ajalt.clikt.core.Context
import com.github.ajalt.clikt.core.UsageError
import com.github.ajalt.clikt.parameters.arguments.argument
import com.github.ajalt.clikt.parameters.arguments.multiple
import com.github.ajalt.clikt.parameters.options.check
import com.github.ajalt.clikt.parameters.options.flag
import com.github.ajalt.clikt.parameters.options.multiple
import com.github.ajalt.clikt.parameters.options.option
import com.github.ajalt.clikt.parameters.types.int

/**
 * The command for adding a new MCP server entry to a Knosh config file.
 *
 * A server's type is inferred, never declared: `--url` makes it remote, and trailing argv (after `--`) or
 * `--commandLine` makes it local. The command validates its input before touching disk, then splices the new entry into
 * the target config file, creating it if absent.
 *
 * @param executor a function that writes the entry and returns an [AddMcpResult], given the server name, the built
 *   [McpServerSpec], whether `--global` was supplied, and whether `--force` was supplied; override in tests to inject a
 *   result without hitting the filesystem
 */
internal class AddMcp(
  private val executor: (String, McpServerSpec, Boolean, Boolean) -> AddMcpResult = addMcpExecutor()
) : SuspendingCliktCommand(name = "add-mcp") {
  /** Help text describing this command for agents and users. */
  override fun help(context: Context): String =
    "Add an MCP server entry to knosh.json. " +
      "Supply exactly one of **--url** (remote), **--commandLine** (local), or trailing argv after `--` (local). " +
      "Use **--global** to target the global config file, and **--force** to replace an existing entry of the same name."

  /** The MCP server's name, used as its key under `mcp`. */
  val name: String by argument("NAME", help = "The MCP server's name, used as its key under mcp.")

  /** The server's argv, supplied as trailing tokens after `--`. Empty when not supplied. */
  val argv: List<String> by argument("ARGV", help = "The local server's argv, given after `--`.").multiple()

  /** The remote server's URL. A non-null value is what makes the server remote. */
  val url: String? by option("--url", help = "The remote server's URL. Presence makes the server remote.")

  /** The local server's command as a single string. Mutually exclusive with trailing argv. */
  val commandLine: String? by
    option("--commandLine", "--command-line", help = "The local server's command as a single string.")

  /** Repeatable `KEY=VALUE` environment variables for a local server. */
  val env: List<String> by
    option("--env", help = "Environment variable for a local server, as KEY=VALUE. Repeatable.").multiple()

  /** Repeatable `NAME=VALUE` HTTP headers for a remote server. */
  val header: List<String> by
    option("--header", help = "HTTP header for a remote server, as NAME=VALUE. Repeatable.").multiple()

  /** The server's timeout in seconds. */
  val timeoutSeconds: Int? by
    option("--timeoutSeconds", "--timeout-seconds", help = "The server's timeout, in seconds.").int().check(
      "--timeoutSeconds must be a positive integer"
    ) {
      it > 0
    }

  /** Whether a startup failure for this server is fatal. */
  val required: Boolean by
    option("--required", help = "Treat a startup failure for this server as fatal.").flag(default = false)

  /** Whether the server is written as disabled. */
  val disabled: Boolean by option("--disabled", help = "Write the server as disabled.").flag(default = false)

  /** Whether to target the global config file instead of the local one. */
  val global: Boolean by
    option("--global", help = "Target ~/.config/knosh/knosh.json instead of .knosh.json.").flag(default = false)

  /** Whether to replace an existing entry of the same name. */
  val force: Boolean by option("--force", help = "Replace an existing entry of the same name.").flag(default = false)

  /** Executes the command. */
  override suspend fun run() {
    val isRemote = url != null
    val sources = buildList {
      if (url != null) add("--url")
      if (commandLine != null) add("--commandLine")
      if (argv.isNotEmpty()) add("trailing argv (after --)")
    }

    if (sources.isEmpty()) {
      throw UsageError("exactly one of --url, --commandLine, or trailing argv (after --) is required")
    }

    if (sources.size > 1) {
      throw UsageError(
        "only one of --url, --commandLine, or trailing argv (after --) may be supplied, but got: ${sources.joinToString(", ")}"
      )
    }

    if (env.isNotEmpty() && isRemote) {
      throw UsageError("--env requires a local server, but --url was supplied")
    }

    if (header.isNotEmpty() && !isRemote) {
      throw UsageError("--header requires a remote server; supply --url to make this server remote")
    }

    val spec =
      McpServerSpec(
        command = argv.takeIf { it.isNotEmpty() },
        commandLine = commandLine,
        url = url,
        environment = env.associate { parseKeyValue(it, "--env") },
        headers = header.associate { parseKeyValue(it, "--header") },
        timeout = timeoutSeconds,
        required = required,
        enabled = !disabled,
      )

    when (val result = executor(name, spec, global, force)) {
      is AddMcpResult.Success -> {
        val verb = if (result.replaced) "Replaced" else "Added"

        echo("$verb MCP server '${result.name}' in ${result.path}")
        echo()
        echo("  \"${result.name}\": ${result.entryJson}")
      }
      is AddMcpResult.Failure -> throw UsageError(result.message)
    }
  }
}

private fun parseKeyValue(input: String, flagName: String): Pair<String, String> {
  val separatorIndex = input.indexOf('=')

  if (separatorIndex < 0) throw UsageError("$flagName value must contain '=': $input")

  return input.substring(0, separatorIndex) to input.substring(separatorIndex + 1)
}
