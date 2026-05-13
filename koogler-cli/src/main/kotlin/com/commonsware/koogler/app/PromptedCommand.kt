package com.commonsware.koogler.app

import com.github.ajalt.clikt.command.SuspendingCliktCommand
import com.github.ajalt.clikt.parameters.options.convert
import com.github.ajalt.clikt.parameters.options.default
import com.github.ajalt.clikt.parameters.options.flag
import com.github.ajalt.clikt.parameters.options.option
import com.github.ajalt.clikt.parameters.options.required
import com.github.ajalt.clikt.parameters.types.int
import com.github.ajalt.clikt.parameters.types.long
import dev.shivathapaa.logger.api.LogLevel
import dev.shivathapaa.logger.api.LoggerFactory
import dev.shivathapaa.logger.core.LoggerConfig
import dev.shivathapaa.logger.formatters.LogEventFormatter
import dev.shivathapaa.logger.formatters.LogFormatters
import dev.shivathapaa.logger.sink.LogSink
import java.io.File

private const val DEFAULT_MAX_ITERATIONS = 50

private val compactLogFormat: LogEventFormatter = LogFormatters.compact(showEmoji = true)

/**
 * Base class for Koogler subcommands that target a specific agent, support execution tuning, and configure logging.
 *
 * Provides shared options for agent targeting (`--agentId`), execution tuning (`--max-iterations`, `--max-retries`,
 * `--retry-delay-ms`, `--exponential-backoff`), and logging (`--log-dir`, `--log-level`, `--log-format`,
 * `--log-full-tool-calls`). [run] installs the logger using the resolved options; subclasses must call `super.run()`
 * before using any logger.
 *
 * @param name the name of the command as it appears in help output; inferred from the class name when `null`
 * @param sinkFactory creates the [LogSink] for this run; receives the resolved log directory (or `null` if `--log-dir`
 *   was not supplied) and the resolved log formatter; override in tests to inject a
 *   [dev.shivathapaa.logger.sink.TestSink]
 */
internal open class PromptedCommand(
  name: String? = null,
  private val sinkFactory: (logDir: File?, formatter: LogEventFormatter) -> LogSink = { logDir, formatter ->
    if (logDir != null) FileSink(logDir, formatter) else NoOpSink()
  },
) : SuspendingCliktCommand(name) {
  /** The ID of the agent to use. */
  val agentId: String by
    option("--agentId", help = "The name of the agent to use, matching an agent ID in the agents directory.").required()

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
  val logDir: File? by
    option("--log-dir", help = "Directory to write log files. Each run appends to a YYYY-MM-DD.log file.").convert {
      File(it)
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

  /** Installs the logger configuration so subcommands can use it. */
  override suspend fun run() {
    val sink = sinkFactory(logDir, logFormat)
    val config = LoggerConfig.Builder().minLevel(logLevel).addSink(sink).build()

    LoggerFactory.install(config)
  }
}
