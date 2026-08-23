package com.commonsware.knosh.app

import ai.koog.agents.core.tools.ToolRegistry
import com.commonsware.knosh.agents.AgentRunConfig
import com.commonsware.knosh.agents.AgentRunMetrics
import com.commonsware.knosh.agents.AgentStatus
import com.commonsware.knosh.agents.McpSessions
import com.commonsware.knosh.api.KnoshApi
import com.commonsware.knosh.api.PromptRunConfig
import com.github.ajalt.clikt.command.SuspendingCliktCommand
import com.github.ajalt.clikt.parameters.options.convert
import com.github.ajalt.clikt.parameters.options.default
import com.github.ajalt.clikt.parameters.options.flag
import com.github.ajalt.clikt.parameters.options.option
import com.github.ajalt.clikt.parameters.types.int
import com.github.ajalt.clikt.parameters.types.long
import dev.shivathapaa.logger.api.LogLevel
import dev.shivathapaa.logger.api.LoggerFactory
import dev.shivathapaa.logger.core.LoggerConfig
import dev.shivathapaa.logger.formatters.LogEventFormatter
import dev.shivathapaa.logger.formatters.LogFormatters
import dev.shivathapaa.logger.sink.LogSink
import kotlinx.coroutines.CoroutineScope
import okio.Path
import okio.Path.Companion.toPath

private const val DEFAULT_MAX_ITERATIONS = 50

private val compactLogFormat: LogEventFormatter = LogFormatters.compact(showEmoji = true)

/** Reports whether the process is attached to an interactive console; used to gate stderr status output. */
internal fun consoleIsInteractive(): Boolean = System.console() != null

/**
 * Builds the [LogSink] for a run: a [FileSink] writing to [logDir] using [formatter] when [logDir] is non-null, or a
 * [NoOpSink] otherwise. The default `sinkFactory` for [PromptedCommand], [InternalPromptedCommand], and
 * [FilePromptedCommand].
 *
 * @param logDir the directory to write log files to, or `null` to disable file logging
 * @param formatter the formatter applied to each log event before it is written
 * @return a [FileSink] when [logDir] is non-null, otherwise a [NoOpSink]
 */
internal fun defaultSinkFactory(logDir: Path?, formatter: LogEventFormatter): LogSink =
  if (logDir != null) FileSink(logDir, formatter) else NoOpSink()

/**
 * Default [PromptedCommand] MCP-session opener: opens sessions via a real [KnoshApi] against the ambient environment.
 * The default `mcpSessionsOpener` for [PromptedCommand], [InternalPromptedCommand], [FilePromptedCommand],
 * [Prompt][com.commonsware.knosh.app.subcommands.Prompt], and [KDocs][com.commonsware.knosh.app.subcommands.KDocs];
 * substituted in tests to avoid touching the real filesystem or spawning real server processes.
 *
 * @param agentId the resolved agent ID whose MCP servers are opened
 * @param scope the coroutine scope used to construct the [KnoshApi] that opens the sessions
 * @return the opened [McpSessions]
 */
internal suspend fun defaultOpenMcpSessions(agentId: String, scope: CoroutineScope): McpSessions =
  KnoshApi(scope).use { it.openMcpSessions(agentId) }

/**
 * Default [PromptedCommand] MCP-session closer: delegates to [McpSessions.close].
 *
 * @param sessions the session set to close
 */
internal suspend fun defaultCloseMcpSessions(sessions: McpSessions) {
  sessions.close()
}

/**
 * Runs a single prompt against an agent, returning its response or `null` if none was produced. Shared by
 * [Prompt][com.commonsware.knosh.app.subcommands.Prompt], [KDocs][com.commonsware.knosh.app.subcommands.KDocs], and
 * [FilePromptedCommand] so their executor parameter is one named type instead of eight bare positional parameters
 * repeated across three files.
 *
 * Parameters, in order: the prompt text, the agent ID, the coroutine scope for the run, the [AgentRunConfig], the
 * [PromptRunConfig], the [ToolRegistry] of tools discovered from connected MCP servers, an optional metrics callback,
 * and an optional status callback.
 */
internal typealias AgentPromptExecutor =
  suspend (
    String,
    String,
    CoroutineScope,
    AgentRunConfig,
    PromptRunConfig,
    ToolRegistry,
    ((AgentRunMetrics) -> Unit)?,
    ((AgentStatus) -> Unit)?,
  ) -> String?

/**
 * Base class for Knosh subcommands that support execution tuning and logging.
 *
 * Provides shared options for execution tuning (`--max-iterations`, `--max-retries`, `--retry-delay-ms`,
 * `--exponential-backoff`), and logging (`--log-dir`, `--log-level`, `--log-format`, `--log-full-prompts`,
 * `--log-full-tool-calls`). [run] installs the logger using the resolved options; subclasses must call `super.run()`
 * before using any logger.
 */
internal open class PromptedCommand(
  name: String? = null,
  /** The agent ID from `defaultAgentId` in `knosh.json`; propagated to subclasses; `null` when not configured. */
  protected val defaultAgentId: String? = null,
  private val sinkFactory: (logDir: Path?, formatter: LogEventFormatter) -> LogSink = ::defaultSinkFactory,
  private val interactive: Boolean = consoleIsInteractive(),
  private val mcpSessionsOpener: suspend (agentId: String, scope: CoroutineScope) -> McpSessions =
    ::defaultOpenMcpSessions,
  private val mcpSessionsCloser: suspend (McpSessions) -> Unit = ::defaultCloseMcpSessions,
) : SuspendingCliktCommand(name) {
  /**
   * The maximum number of LLM iterations the agent is allowed to perform. Defaults to 50, matching the Koog framework
   * default.
   */
  val maxIterations: Int by
    option(
        "--max-iterations",
        help =
          "Maximum number of LLM API calls allowed per run. Increase for complex multi-step tasks. Default: $DEFAULT_MAX_ITERATIONS.",
      )
      .int()
      .default(DEFAULT_MAX_ITERATIONS)

  /** The maximum number of retry attempts after a transient failure. Defaults to 0 (no retries). */
  val maxRetries: Int by
    option("--max-retries", help = "Number of times to retry after a transient failure. Default: 0 (no retries).")
      .int()
      .default(0)

  /**
   * The delay in milliseconds before each retry. For exponential backoff, this is the initial delay that doubles on
   * each subsequent retry. Defaults to 0.
   */
  val retryDelayMs: Long by
    option(
        "--retry-delay-ms",
        help =
          "Milliseconds to wait before each retry. With **--exponential-backoff**, this is the initial delay. Default: 0.",
      )
      .long()
      .default(0L)

  /**
   * When `true`, the retry delay doubles on each attempt (exponential backoff). When `false` (default), a fixed delay
   * of [retryDelayMs] is used for every retry.
   */
  val exponentialBackoff: Boolean by
    option("--exponential-backoff", help = "Double the retry delay on each attempt instead of using a fixed delay.")
      .flag(default = false)

  /**
   * Sampling temperature override in [0.0, 2.0]. When `null` (the default), the agent configuration file's temperature
   * value is used.
   */
  val temperature: Double? by
    option(
        "--temperature",
        help = "Sampling temperature in [0.0, 2.0]. Overrides the agent config value. Default: use agent config.",
      )
      .convert { value ->
        val d = value.toDoubleOrNull() ?: fail("Temperature must be a number, got: $value")
        if (d !in 0.0..2.0) fail("Temperature must be in [0.0, 2.0], got: $d")
        d
      }

  /** The directory in which log files are written, or `null` when logging to a file is disabled. */
  val logDir: Path? by
    option("--log-dir", help = "Directory to write log files. Each run appends to a YYYY-MM-DD.log file.").convert {
      it.toPath()
    }

  /** The minimum log level that is emitted. Events below this level are silently dropped. */
  val logLevel: LogLevel by
    option("--log-level", help = "Minimum severity level to log: TRACE, DEBUG, INFO, WARN, ERROR. Default: WARN.")
      .convert { value ->
        LogLevel.entries.find { it.name.equals(value, ignoreCase = true) }
          ?: fail("Invalid log level '$value'. Valid values: ${LogLevel.entries.map { it.name }}")
      }
      .default(LogLevel.WARN)

  /**
   * The formatter applied to each log event before it is written to the sink. Accepted values: `compact`, `default`,
   * `json`, `pretty`.
   */
  val logFormat: LogEventFormatter by
    option("--log-format", help = "Log line format: compact (default), default, json, pretty.")
      .convert { value ->
        when (value.lowercase()) {
          "compact" -> compactLogFormat
          "default" -> LogFormatters.default(showEmoji = true)
          "json" -> LogFormatters.json(showEmoji = false)
          "pretty" -> LogFormatters.pretty(showEmoji = true)
          else -> fail("Invalid log format '$value'. Valid values: compact, default, json, pretty")
        }
      }
      .default(compactLogFormat)

  /**
   * When `true`, prompt input and response are logged in full without truncation. When `false` (default), texts longer
   * than 200 characters are replaced with a character count.
   */
  val logFullPrompts: Boolean by
    option(
        "--log-full-prompts",
        help = "Log prompt input and response in full. By default, long text is replaced with a character count.",
      )
      .flag(default = false)

  /**
   * When `true`, tool call arguments and results are logged in full without redaction. When `false` (default), fields
   * that typically hold large amounts of text are replaced with a char-count placeholder.
   */
  val logFullToolCalls: Boolean by
    option(
        "--log-full-tool-calls",
        help =
          "Log tool call arguments and results in full. By default, large text fields are replaced with a character count.",
      )
      .flag(default = false)

  /**
   * When `true`, prints an agent-run metrics summary (token counts, call counts, elapsed time) to stderr after the run
   * completes. The summary is shown only when stderr is also an interactive terminal. Defaults to `false`.
   */
  val benchmark: Boolean by
    option("--benchmark", help = "Print an agent-run metrics summary (tokens, calls, time) to stderr after the run.")
      .flag(default = false)

  /**
   * Builds a [StatusLine] for live progress when stderr is interactive and the command is not running iterations
   * concurrently; returns `null` otherwise, in which case no status line is shown.
   *
   * @param effectiveParallel the resolved maximum number of concurrent iterations; `1` means sequential
   * @return a [StatusLine] writing to stderr, or `null` when no status line should be shown
   */
  protected fun newStatusLine(effectiveParallel: Int): StatusLine? =
    if (interactive && effectiveParallel <= 1) StatusLine() else null

  /**
   * Reports whether the `--benchmark` summary should be printed: the flag is set and stderr is interactive.
   *
   * @return `true` when the metrics summary should be emitted
   */
  protected fun benchmarkEnabled(): Boolean = benchmark && interactive

  /**
   * Emits benchmark metrics to stderr if benchmarking is enabled.
   *
   * @param startMs the start time in milliseconds from [System.currentTimeMillis]
   * @param metrics the list of per-run metrics to aggregate; null entries are filtered out
   */
  protected fun emitBenchmark(startMs: Long, metrics: List<AgentRunMetrics?>) {
    if (benchmarkEnabled()) {
      val elapsed = System.currentTimeMillis() - startMs
      val aggregate = AgentRunMetrics.aggregate(metrics.filterNotNull(), elapsed)

      echo("---", err = true)
      echo(aggregate.format(), err = true)
    }
  }

  /**
   * Opens the MCP sessions enabled for [agentId] via [mcpSessionsOpener]. Overridden, or [mcpSessionsOpener] is
   * substituted, in tests to avoid touching the real environment or spawning real server processes.
   *
   * @param agentId the resolved agent ID whose MCP servers are opened
   * @param scope the coroutine scope used to construct the [KnoshApi] that opens the sessions
   * @return the opened [McpSessions]
   */
  protected open suspend fun openMcpSessions(agentId: String, scope: CoroutineScope): McpSessions =
    mcpSessionsOpener(agentId, scope)

  /**
   * Closes [sessions] via [mcpSessionsCloser]. Overridden, or [mcpSessionsCloser] is substituted, in tests to observe
   * that a session set was closed.
   *
   * @param sessions the session set to close
   */
  protected open suspend fun closeMcpSessions(sessions: McpSessions) {
    mcpSessionsCloser(sessions)
  }

  /**
   * Opens the MCP sessions enabled for [agentId] via [openMcpSessions], runs [block] with them, then closes them via
   * [closeMcpSessions] whether [block] returns normally or throws.
   *
   * @param T the result type of [block]
   * @param agentId the resolved agent ID whose MCP servers are opened for the duration of [block]
   * @param scope the coroutine scope used to construct the [KnoshApi] that opens the sessions
   * @param block the work to run while the MCP sessions are open; receives the opened [McpSessions]
   * @return the result of [block]
   */
  protected suspend fun <T> withMcpSessions(
    agentId: String,
    scope: CoroutineScope,
    block: suspend (McpSessions) -> T,
  ): T {
    val sessions = openMcpSessions(agentId, scope)

    try {
      return block(sessions)
    } finally {
      closeMcpSessions(sessions)
    }
  }

  /** Installs the logger configuration so subcommands can use it. */
  override suspend fun run() {
    val sink = sinkFactory(logDir, logFormat)
    val config = LoggerConfig.Builder().minLevel(logLevel).addSink(sink).build()

    LoggerFactory.install(config)
  }
}
