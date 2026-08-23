package com.commonsware.knosh.app.subcommands

import ai.koog.agents.core.tools.ToolRegistry
import com.commonsware.knosh.agents.AgentRunConfig
import com.commonsware.knosh.agents.AgentRunMetrics
import com.commonsware.knosh.agents.McpSessions
import com.commonsware.knosh.api.PromptRunConfig
import com.commonsware.knosh.api.RetryPolicy
import com.commonsware.knosh.api.readOnlyToolIds
import com.commonsware.knosh.app.AgentPromptExecutor
import com.commonsware.knosh.app.FileSink
import com.commonsware.knosh.app.InternalPromptedCommand
import com.commonsware.knosh.app.NoOpSink
import com.commonsware.knosh.app.StatusLine
import com.commonsware.knosh.app.agentPromptExecutor
import com.commonsware.knosh.app.consoleIsInteractive
import com.commonsware.knosh.app.defaultCloseMcpSessions
import com.commonsware.knosh.app.defaultOpenMcpSessions
import com.commonsware.knosh.app.parallelMap
import com.github.ajalt.clikt.core.Context
import com.github.ajalt.clikt.parameters.arguments.argument
import com.github.ajalt.clikt.parameters.arguments.multiple
import com.github.ajalt.clikt.parameters.options.check
import com.github.ajalt.clikt.parameters.options.option
import com.github.ajalt.clikt.parameters.types.int
import dev.shivathapaa.logger.api.LoggerFactory
import dev.shivathapaa.logger.core.LogContext
import dev.shivathapaa.logger.coroutines.withLogContext
import dev.shivathapaa.logger.formatters.LogEventFormatter
import dev.shivathapaa.logger.sink.LogSink
import java.io.File
import java.util.UUID
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import okio.Path

/** Sentinel returned by the agent when a file requires no KDoc changes. */
private const val NO_CHANGES_SENTINEL = "NO_CHANGES"

/** Default sampling temperature for KDoc generation — low enough to suppress preamble, high enough to vary phrasing. */
private const val KDOCS_DEFAULT_TEMPERATURE = 0.2

private const val PARALLEL_MAX = 32

/**
 * Returns the prompt text sent to the agent for a single Kotlin source file.
 *
 * @param filePath the canonical path of the file to process
 * @param preamble optional text prepended before the standard instructions, separated by a blank line; used by
 *   [kdocsRetryPrompt] to communicate a prior failure and its reason
 */
private fun kdocsPrompt(filePath: String, preamble: String? = null): String = buildString {
  if (preamble != null) {
    appendLine(preamble)
    appendLine()
  }

  append(
    """
      Process the Kotlin source file at: $filePath

      1. Use the text-read tool to read the file contents.
      2. Review every declaration in the file. For each one:
         - Add a KDoc comment if it is missing.
         - Update an existing KDoc comment that is incomplete or out of date.
         - For public functions, ensure every parameter and the return type are documented.
      3. You may use the other available tools to examine the rest of the project to understand
         context that will help you write accurate, useful KDoc comments.
      4. If changes are needed, return ONLY the complete, revised Kotlin source code. Do NOT
         include any preamble, explanation, or markdown code fences. The first line of your
         response must be identical to the first line of the original file. The first character
         of your response must be the first character of the Kotlin source (typically 'p' from
         'package'). Do not revise or repeat your output; give the final result only.
      5. If no changes are needed, respond with exactly: NO_CHANGES
         Do not add backticks, quotes, or any other text — just the literal word NO_CHANGES.
      """
      .trimIndent()
  )
}

/**
 * Returns the prompt text sent to the agent on a retry attempt after a validation failure.
 *
 * @param filePath the canonical path of the file being processed
 * @param failureReason a human-readable description of why the previous response was rejected
 */
private fun kdocsRetryPrompt(filePath: String, failureReason: String): String =
  kdocsPrompt(filePath, preamble = "Your previous response was rejected.\n\nReason: $failureReason")

/**
 * Strips a single pair of markdown code fences if the entire response is wrapped in them. Returns [response] unchanged
 * if it does not start with ` ``` `. Uses line-by-line boundary detection to avoid false matches from embedded
 * triple-backticks (e.g., inside triple-quoted strings in Kotlin source).
 *
 * @param response the raw agent response string
 */
private fun stripCodeFences(response: String): String {
  val trimmed = response.trim()

  if (!trimmed.startsWith("```")) return trimmed

  val lines = trimmed.lines()
  val closingIndex = lines.indexOfLast { it.trim() == "```" }

  return if (closingIndex > 0) {
    lines.subList(1, closingIndex).joinToString("\n").trim()
  } else {
    trimmed
  }
}

/** List of keywords and modifiers that commonly start Kotlin source code. */
private val KOTLIN_LEADING_TOKENS =
  listOf(
    "package ",
    "import ",
    "//",
    "/*",
    "@",
    "public ",
    "internal ",
    "private ",
    "protected ",
    "abstract ",
    "class ",
    "data ",
    "enum ",
    "fun ",
    "inline ",
    "interface ",
    "object ",
    "open ",
    "operator ",
    "override ",
    "sealed ",
    "typealias ",
    "val ",
    "var ",
  )

/**
 * Checks whether the given text looks like valid Kotlin source code by examining its first non-whitespace token.
 *
 * @param text the text to check
 * @return `true` if the text starts with a recognized Kotlin token
 */
private fun looksLikeKotlin(text: String): Boolean = KOTLIN_LEADING_TOKENS.any { text.trimStart().startsWith(it) }

/**
 * Extracts the last code block from a response that may contain preamble or multiple blocks. The last block is assumed
 * to be the agent's final attempt and thus most likely to be correct.
 *
 * @param response the full agent response
 * @return the content between the last opening and closing fence (excluding the fences), or `null` if no valid pair is
 *   found
 */
private fun extractLastCodeBlock(response: String): String? {
  val lines = response.lines()
  val closingIndex = lines.indexOfLast { it.trim() == "```" }

  if (closingIndex < 0) return null

  var openingIndex = -1

  for (i in closingIndex - 1 downTo 0) {
    if (lines[i].trim().startsWith("```")) {
      openingIndex = i
      break
    }
  }

  return if (openingIndex >= 0) {
    lines.subList(openingIndex + 1, closingIndex).joinToString("\n").trim()
  } else {
    null
  }
}

/** Returns the first non-blank line of [text], or `null` if [text] contains only blank lines. */
private fun firstNonBlankLine(text: String): String? = text.lines().firstOrNull { it.isNotBlank() }

/**
 * Validates a candidate Kotlin response against the expected first line of the source file.
 *
 * @param revised the candidate Kotlin source text (already stripped of code fences)
 * @param expectedFirstLine the first non-blank line of the original file, or `null` if the file was empty
 * @return `null` when the response is valid; a human-readable failure reason otherwise
 */
@Suppress("detekt:ReturnCount")
private fun validateKotlinResponse(revised: String, expectedFirstLine: String?): String? {
  if (!looksLikeKotlin(revised)) {
    return revised.trim().lines().firstOrNull() ?: "Agent response was not valid Kotlin"
  }

  if (expectedFirstLine != null) {
    val actualFirstLine = firstNonBlankLine(revised)

    if (actualFirstLine != expectedFirstLine) {
      return "Response must begin with: $expectedFirstLine"
    }
  }

  return null
}

/**
 * Computes the delay in milliseconds before retry attempt [attempt] (1-based) using [retryPolicy].
 *
 * @param retryPolicy the configured retry policy
 * @param attempt the 1-based retry attempt number
 * @return delay in milliseconds
 */
private fun computeKDocsRetryDelay(retryPolicy: RetryPolicy, attempt: Int): Long =
  if (retryPolicy.exponentialBackoff) retryPolicy.retryDelayMs shl (attempt - 1) else retryPolicy.retryDelayMs

/** Outcome of processing a single valid source file through the agent. */
private data class FileProcessResult(
  /** The file that was processed. */
  val file: File,
  /** `true` when the agent returned revised content that was written to disk. */
  val wasModified: Boolean,
  /** Non-null when the file could not be processed; contains a human-readable reason. */
  val errorMessage: String?,
)

/** The command for adding and updating KDoc comments in Kotlin source files. */
internal class KDocs(
  defaultAgentId: String? = null,
  sinkFactory: (logDir: Path?, formatter: LogEventFormatter) -> LogSink = { logDir, formatter ->
    if (logDir != null) FileSink(logDir, formatter) else NoOpSink()
  },
  interactive: Boolean = consoleIsInteractive(),
  /**
   * Runs the agent for a single file. Receives the prompt text, the agent ID, the coroutine scope, the run config, an
   * optional metrics callback, and an optional status callback; returns the agent response or `null` if no response was
   * produced.
   *
   * The default implementation creates a [KnoshApi][com.commonsware.knosh.api.KnoshApi] per call, via
   * [agentPromptExecutor]. [KnoshApi][com.commonsware.knosh.api.KnoshApi] is designed to be cheap to instantiate, so
   * this is safe; see its class KDoc for the contract.
   */
  private val executor: AgentPromptExecutor = agentPromptExecutor(),
  mcpSessionsOpener: suspend (agentId: String, scope: CoroutineScope) -> McpSessions = ::defaultOpenMcpSessions,
  mcpSessionsCloser: suspend (McpSessions) -> Unit = ::defaultCloseMcpSessions,
) :
  InternalPromptedCommand(
    name = "kdocs",
    defaultAgentId = defaultAgentId,
    sinkFactory = sinkFactory,
    interactive = interactive,
    mcpSessionsOpener = mcpSessionsOpener,
    mcpSessionsCloser = mcpSessionsCloser,
  ) {
  /** Help text describing this command for agents and users. */
  override fun help(context: Context): String =
    "Add and update KDoc comments in the listed Kotlin source files. " +
      "Identify the agent with **--agentId**. " +
      "Supply one or more FILES as trailing arguments; shell glob expansion is supported."

  /**
   * The list of file paths to process. At least one entry is required. Shell glob expansion is performed by the shell
   * before these arguments reach this command.
   */
  val files: List<String> by argument("FILES", help = "One or more Kotlin files to process").multiple(required = true)

  /**
   * Maximum number of files to process concurrently. When absent, defaults to `1` (sequential). Must be in `[1,
   * $PARALLEL_MAX]`.
   */
  val parallel: Int? by
    option("--parallel", help = "Maximum number of files to process concurrently (1..$PARALLEL_MAX). Default: 1.")
      .int()
      .check("parallel must be in [1, $PARALLEL_MAX]") { it in 1..PARALLEL_MAX }

  /** Executes the command. */
  override suspend fun run() {
    super.run()

    val scope = CoroutineScope(SupervisorJob())
    val ctx =
      LogContext(mapOf("agentId" to agentId, "fileCount" to files.size, "requestId" to UUID.randomUUID().toString()))

    try {
      withLogContext(ctx) {
        val (validFiles, couldNotProcess) = partitionInputFiles(files)
        val agentConfig =
          AgentRunConfig(
            logFullToolCalls = logFullToolCalls,
            maxIterations = maxIterations,
            allowedToolIds = readOnlyToolIds,
            temperature = temperature ?: KDOCS_DEFAULT_TEMPERATURE,
          )
        val promptConfig =
          PromptRunConfig(
            logFullPrompts = logFullPrompts,
            retryPolicy = RetryPolicy(maxRetries, retryDelayMs, exponentialBackoff),
          )

        withMcpSessions(agentId, scope) { sessions ->
          processAndReport(validFiles, couldNotProcess, agentConfig, promptConfig, scope, sessions.toolRegistry)
        }
      }
    } finally {
      scope.cancel()
    }
  }

  /**
   * Processes [validFiles] in parallel, categorizes the outcomes, logs a summary, and echoes the report.
   *
   * @param validFiles the files to process; caller has already verified each exists and is readable
   * @param couldNotProcess accumulates (path, reason) error entries; mutable so failures from parallel execution are
   *   appended here
   * @param agentConfig the [AgentRunConfig] to pass to the executor for each file
   * @param promptConfig the [PromptRunConfig] to pass to the executor for each file
   * @param scope the [CoroutineScope] to pass to the executor for each file
   * @param mcpTools the [ToolRegistry] of tools discovered from connected MCP servers, passed to the executor for each
   *   file
   */
  private suspend fun processAndReport(
    validFiles: List<File>,
    couldNotProcess: MutableList<Pair<String, String>>,
    agentConfig: AgentRunConfig,
    promptConfig: PromptRunConfig,
    scope: CoroutineScope,
    mcpTools: ToolRegistry,
  ) {
    val modified = mutableListOf<File>()
    val unmodified = mutableListOf<File>()
    val effectiveParallel = parallel ?: 1
    val statusLine = newStatusLine(effectiveParallel)
    val benchmarkStart = System.currentTimeMillis()
    val outcomes =
      parallelMap(validFiles, effectiveParallel) { file ->
        processFile(file, agentConfig, promptConfig, scope, mcpTools, statusLine)
      }

    statusLine?.clear()

    for ((file, wasModified, errorMessage) in outcomes.map { it.first }) {
      when {
        errorMessage != null -> couldNotProcess += file.path to errorMessage
        wasModified -> modified += file
        else -> unmodified += file
      }
    }

    val report = formatKDocsReport(modified, unmodified, couldNotProcess)

    LoggerFactory.get("knosh.kdocs").info {
      "KDocs report: ${modified.size} modified, ${unmodified.size} not modified, " +
        "${couldNotProcess.size} could not process"
    }

    echo(report)

    emitBenchmark(benchmarkStart, outcomes.map { it.second })
  }

  /**
   * Calls the executor for a single valid file and writes the response to disk if the agent returned revised content
   * (i.e., did not return [NO_CHANGES_SENTINEL]).
   *
   * @param file the file to process; caller has already verified it exists and is readable
   * @param agentConfig the [AgentRunConfig] to pass to the executor
   * @param promptConfig the [PromptRunConfig] to pass to the executor
   * @param scope the [CoroutineScope] to pass to the executor
   * @param mcpTools the [ToolRegistry] of tools discovered from connected MCP servers, passed to the executor
   * @param statusLine the live status line to advance during the run, or `null` when none is shown
   * @return the [FileProcessResult] describing the outcome, paired with the run's [AgentRunMetrics], or `null` metrics
   *   when the agent reported none
   */
  @Suppress("detekt:TooGenericExceptionCaught", "detekt:LoopWithTooManyJumpStatements", "detekt:NestedBlockDepth")
  private suspend fun processFile(
    file: File,
    agentConfig: AgentRunConfig,
    promptConfig: PromptRunConfig,
    scope: CoroutineScope,
    mcpTools: ToolRegistry,
    statusLine: StatusLine?,
  ): Pair<FileProcessResult, AgentRunMetrics?> {
    val expectedFirstLine = firstNonBlankLine(file.readText())
    var attempt = 0
    var prompt = kdocsPrompt(file.canonicalPath)
    var result: FileProcessResult? = null
    var capturedMetrics: AgentRunMetrics? = null

    while (result == null) {
      result =
        try {
          val response =
            executor(
              prompt,
              agentId,
              scope,
              agentConfig,
              promptConfig,
              mcpTools,
              { capturedMetrics = it },
              statusLine?.let { line -> { line.update(it) } },
            )

          if (response == null) {
            FileProcessResult(file, false, "No response from agent")
          } else {
            val stripped = stripCodeFences(response)
            val revised =
              if (!looksLikeKotlin(stripped) && stripped.trim() != NO_CHANGES_SENTINEL) {
                extractLastCodeBlock(response) ?: stripped
              } else {
                stripped
              }

            if (revised.trim() == NO_CHANGES_SENTINEL) {
              FileProcessResult(file, false, null)
            } else {
              val failureReason = validateKotlinResponse(revised, expectedFirstLine)

              when {
                failureReason == null -> {
                  file.writeText(revised.trimEnd() + "\n")
                  FileProcessResult(file, true, null)
                }
                attempt >= promptConfig.retryPolicy.maxRetries -> FileProcessResult(file, false, failureReason)
                else -> {
                  attempt++
                  delay(computeKDocsRetryDelay(promptConfig.retryPolicy, attempt).milliseconds)
                  prompt = kdocsRetryPrompt(file.canonicalPath, failureReason)
                  null
                }
              }
            }
          }
        } catch (e: Exception) {
          FileProcessResult(file, false, e.message ?: "Could not process file")
        }
    }

    return result to capturedMetrics
  }
}

/**
 * Partitions [paths] into valid readable files and a list of (path, reason) failure entries for paths that cannot be
 * read.
 *
 * @param paths the raw file-path strings supplied by the caller
 * @return a pair of the valid [File] list and a mutable list of (path, reason) error entries
 */
private fun partitionInputFiles(paths: List<String>): Pair<List<File>, MutableList<Pair<String, String>>> {
  val couldNotProcess = mutableListOf<Pair<String, String>>()
  val validFiles = mutableListOf<File>()

  for (path in paths) {
    val file = File(path)

    when {
      !file.exists() -> couldNotProcess += path to "File does not exist"
      file.isDirectory -> couldNotProcess += path to "Path is a directory"
      !file.canRead() -> couldNotProcess += path to "File is not readable"
      else -> validFiles += file
    }
  }

  return validFiles to couldNotProcess
}

private fun formatKDocsReport(
  modified: List<File>,
  unmodified: List<File>,
  couldNotProcess: List<Pair<String, String>>,
): String = buildString {
  appendLine("## Modified (${modified.size})")
  appendLine()

  if (modified.isEmpty()) {
    appendLine("*(none)*")
  } else {
    for (file in modified) appendLine("- `${file.canonicalPath}`")
  }

  appendLine()
  appendLine("## Not Modified (${unmodified.size})")
  appendLine()

  if (unmodified.isEmpty()) {
    appendLine("*(none)*")
  } else {
    for (file in unmodified) appendLine("- `${file.canonicalPath}`")
  }

  appendLine()
  append("## Could Not Process (${couldNotProcess.size})")

  if (couldNotProcess.isNotEmpty()) {
    appendLine()
    appendLine()

    couldNotProcess.forEachIndexed { index, (path, reason) ->
      if (index == couldNotProcess.lastIndex) {
        append("- `$path`: $reason")
      } else {
        appendLine("- `$path`: $reason")
      }
    }
  }
}
