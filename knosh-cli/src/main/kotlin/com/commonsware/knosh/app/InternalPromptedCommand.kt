package com.commonsware.knosh.app

import com.commonsware.knosh.agents.McpSessions
import com.github.ajalt.clikt.parameters.options.option
import dev.shivathapaa.logger.formatters.LogEventFormatter
import dev.shivathapaa.logger.sink.LogSink
import kotlinx.coroutines.CoroutineScope
import okio.Path

/**
 * Knosh subcommand base for built-in commands that accept an optional `--agentId`, falling back to [defaultAgentId]
 * from `knosh.json` when the option is absent.
 *
 * Resolves the agent ID in [run] (after `super.run()` installs the logger). Subclasses read the resolved value via the
 * [agentId] property, which is available from the start of the subclass's own [run] body.
 *
 * @param name the name of the command as it appears in help output; inferred from the class name when `null`
 * @param defaultAgentId the agent ID from `defaultAgentId` in `knosh.json`; used when `--agentId` is not supplied; when
 *   `null` and `--agentId` is also absent, [run] fails with a [com.github.ajalt.clikt.core.UsageError]
 * @param sinkFactory creates the [LogSink] for this run; see [PromptedCommand]
 * @param interactive when `true`, stderr is treated as an interactive terminal; set to `false` in tests to suppress
 *   status output
 * @param mcpSessionsOpener opens the MCP sessions for a run; see [PromptedCommand]; substituted in tests
 * @param mcpSessionsCloser closes a run's MCP sessions; see [PromptedCommand]; substituted in tests
 */
internal open class InternalPromptedCommand(
  name: String? = null,
  defaultAgentId: String? = null,
  sinkFactory: (logDir: Path?, formatter: LogEventFormatter) -> LogSink = ::defaultSinkFactory,
  interactive: Boolean = consoleIsInteractive(),
  mcpSessionsOpener: suspend (agentId: String, scope: CoroutineScope) -> McpSessions = ::defaultOpenMcpSessions,
  mcpSessionsCloser: suspend (McpSessions) -> Unit = ::defaultCloseMcpSessions,
) :
  PromptedCommand(
    name = name,
    defaultAgentId = defaultAgentId,
    sinkFactory = sinkFactory,
    interactive = interactive,
    mcpSessionsOpener = mcpSessionsOpener,
    mcpSessionsCloser = mcpSessionsCloser,
  ) {
  /** Optional explicit agent ID supplied on the command line. `null` when `--agentId` is absent. */
  private val agentIdOption: String? by
    option("--agentId", help = "The name of the agent to use, matching an agent ID in the agents directory.")

  /**
   * The resolved agent ID, available after [run] is called. It is the `--agentId` value when supplied, or
   * [defaultAgentId] otherwise. Using it before [run] throws [UninitializedPropertyAccessException].
   */
  protected lateinit var agentId: String

  /**
   * Resolves [agentId] from the CLI option or [defaultAgentId]; fails with a [com.github.ajalt.clikt.core.UsageError]
   * when neither is provided.
   */
  override suspend fun run() {
    super.run()
    agentId =
      agentIdOption
        ?: defaultAgentId
        ?: currentContext.fail("--agentId: required (no defaultAgentId is configured in knosh.json)")
  }
}
