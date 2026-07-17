package com.commonsware.knosh.tools

import ai.koog.agents.core.tools.SimpleTool
import ai.koog.agents.core.tools.Tool
import ai.koog.agents.core.tools.annotations.LLMDescription
import ai.koog.agents.core.tools.fail
import ai.koog.agents.core.tools.validate
import ai.koog.serialization.typeToken
import com.commonsware.knosh.common.RuntimeContext
import com.commonsware.knosh.tools.util.resolveSearchRoot
import com.commonsware.knosh.tools.util.walkMatchingFiles
import dev.drewhamilton.poko.Poko
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import okio.IOException
import okio.buffer

private const val DEFAULT_MATCH_LIMIT = 100
private const val DEFAULT_MAX_LINE_LENGTH = 100000
private const val DEFAULT_TIMEOUT_MILLIS = 5000
private const val MAX_LINE_LENGTH = 2000
private const val NANOS_PER_MILLI = 1_000_000L

// Gates how often charAt() reads the clock; checking every call is wasteful.
private const val CLOCK_CHECK_INTERVAL = 8192

/** Thrown by [DeadlineCheckingCharSequence.get] once the wall-clock time budget is exhausted. */
private class GrepTimeBudgetExceeded : RuntimeException()

/**
 * A [CharSequence] view over [source] whose [get] checks a deadline and throws [GrepTimeBudgetExceeded] once
 * [deadlineNanos] has passed. `java.util.regex` calls `charAt` (Kotlin's [get]) constantly, even mid-backtrack, so this
 * is the one mechanism that can interrupt an already-running match.
 */
internal class DeadlineCheckingCharSequence(private val source: CharSequence, private val deadlineNanos: Long) :
  CharSequence {
  private var callCount = 0

  override val length: Int
    get() = source.length

  override fun get(index: Int): Char {
    callCount++

    if (callCount % CLOCK_CHECK_INTERVAL == 0 && System.nanoTime() > deadlineNanos) {
      throw GrepTimeBudgetExceeded()
    }

    return source[index]
  }

  override fun subSequence(startIndex: Int, endIndex: Int): CharSequence =
    DeadlineCheckingCharSequence(source.subSequence(startIndex, endIndex), deadlineNanos)
}

// Raw string is exempt from MaxLineLength per project Detekt config (excludeRawStrings: true)
private fun describeGrep(maxMatches: Int): String =
  """
  You MUST use this tool to search file contents for text matching a pattern. You do not have access to a shell, Bash, or any command-line tools — do not guess whether files contain specific content.

  Usage:
  - Results are grouped by file and sorted by modification time (most recent first)
  - pattern uses Java regex syntax (java.util.regex)
  - include is an optional Java glob pattern restricting which files are searched (e.g. "*.kt",
    "**/*.json"); same syntax as the glob tool — **/*.ext requires at least one directory separator
    before the filename, so use *.ext to match files directly in the search root; if omitted, all
    files are searched
  - Returns at most $maxMatches matches; if truncated, a note is appended
  - Returns "No matches found" if nothing matches
  - Unreadable and binary files are silently skipped
  """
    .trimIndent()

/**
 * Tool that searches files in a directory tree for lines matching a Java regex pattern, returning results grouped by
 * file and sorted by modification time (most recent first).
 *
 * @param dispatcher the coroutine dispatcher used for file I/O
 * @param context the runtime context
 * @param maxMatches the maximum number of matches to return before the results are truncated; defaults to 100
 * @param maxLineLength the maximum number of characters per line fed to the regex matcher; defaults to 100000
 * @param timeoutNanos the wall-clock time budget in nanoseconds for the whole search; defaults to 5000ms worth of
 *   nanoseconds
 */
public class GrepTool(
  private val dispatcher: CoroutineDispatcher,
  private val context: RuntimeContext,
  private val maxMatches: Int = DEFAULT_MATCH_LIMIT,
  private val maxLineLength: Int = DEFAULT_MAX_LINE_LENGTH,
  private val timeoutNanos: Long = DEFAULT_TIMEOUT_MILLIS * NANOS_PER_MILLI,
) :
  SimpleTool<GrepTool.Args>(argsType = typeToken<Args>(), name = "grep", description = describeGrep(maxMatches)),
  LimitConfigurable {
  /**
   * Arguments for [GrepTool].
   *
   * @property pattern the Java regex pattern to search for in file contents
   * @property path the directory to search; defaults to the current working directory
   * @property include an optional Java glob pattern restricting which files are searched
   */
  @Serializable
  @Poko
  public class Args(
    @property:LLMDescription("REQUIRED. The Java regex pattern to search for in file contents.")
    public val pattern: String,
    @property:LLMDescription(
      "OPTIONAL. The directory to search in. Defaults to the current working directory. " +
        "IMPORTANT: Omit this field to use the default directory. " +
        "DO NOT enter \"undefined\" or \"null\" — simply omit it for the default behavior."
    )
    public val path: String? = null,
    @property:LLMDescription(
      "OPTIONAL. Java glob pattern to restrict which files are searched (e.g. \"*.kt\", \"**/*.json\"). " +
        "Note: **/*.ext requires at least one directory separator before the filename; " +
        "use *.ext to match files directly in the search root. If omitted, all files are searched."
    )
    public val include: String? = null,
  ) : HasFilesystemPaths {
    override fun getFilesystemPaths(): List<String> = listOfNotNull(path)
  }

  override fun withLimits(limits: ToolLimits): Tool<*, *> =
    GrepTool(
      dispatcher,
      context,
      limits.grepMaxMatches,
      limits.grepMaxLineLength,
      limits.grepTimeoutMillis * NANOS_PER_MILLI,
    )

  private data class Match(val path: okio.Path, val lineNumber: Int, val lineText: String, val fileMtime: Long)

  /** The outcome of a (possibly time-limited) search: the matches collected so far and whether the budget ran out. */
  private data class SearchResult(val matches: List<Match>, val timedOut: Boolean)

  /**
   * Searches files under the search root for lines matching [Args.pattern], returning results grouped by file and
   * sorted by modification time descending (most recent first).
   *
   * @param args the pattern, optional search root, and optional file glob filter
   * @return formatted match results, or `"No matches found"` if nothing matches
   */
  override suspend fun execute(args: Args): String =
    withContext(dispatcher) {
      val root = resolveSearchRoot(args.path, context.workingDir, context.userHome)

      validate(context.fileSystem.exists(root)) { "Path does not exist: $root" }
      validate(context.fileSystem.metadata(root).isDirectory) { "Path is not a directory: $root" }

      val regex =
        try {
          Regex(args.pattern)
        } catch (e: IllegalArgumentException) {
          fail("Invalid regex pattern '${args.pattern}': ${e.message}")
        }
      val deadlineNanos = System.nanoTime() + timeoutNanos
      val result = collectMatches(root, args.include, regex, deadlineNanos)
      val truncated = result.matches.size > maxMatches
      val matches = if (truncated) result.matches.take(maxMatches) else result.matches
      val sorted = matches.sortedWith(compareByDescending<Match> { it.fileMtime }.thenBy { it.lineNumber })
      val timeoutMillis = timeoutNanos / NANOS_PER_MILLI
      val timeoutNote = "(Search stopped after ${timeoutMillis}ms time budget; results may be incomplete.)"

      when {
        sorted.isEmpty() && result.timedOut -> timeoutNote
        sorted.isEmpty() -> "No matches found"
        else -> formatMatches(sorted, truncated, result.timedOut, timeoutNote)
      }
    }

  // Intentionally swallows GrepTimeBudgetExceeded: it is a control-flow signal, not an error to report, and its
  // occurrence is already communicated to the caller via SearchResult.timedOut.
  @Suppress("SwallowedException")
  private fun collectMatches(root: okio.Path, include: String?, regex: Regex, deadlineNanos: Long): SearchResult {
    val cap = maxMatches + 1
    val collected = mutableListOf<Match>()
    var timedOut = false

    try {
      outer@ for (file in walkMatchingFiles(root, include, context.fileSystem)) {
        for (match in findMatchesInFile(file, regex, context.fileSystem, maxLineLength, deadlineNanos)) {
          collected.add(match)

          if (collected.size >= cap) break@outer
        }
      }
    } catch (e: GrepTimeBudgetExceeded) {
      timedOut = true
    }

    return SearchResult(collected, timedOut)
  }

  private fun formatMatches(sorted: List<Match>, truncated: Boolean, timedOut: Boolean, timeoutNote: String): String =
    buildString {
      append("Found ${sorted.size} matches")
      append("\n")
      sorted
        .groupBy { it.path }
        .forEach { (filePath, fileMatches) ->
          append("\n")
          append("$filePath:\n")
          fileMatches.forEach { match -> append(" Line ${match.lineNumber}: ${match.lineText}\n") }
        }
      if (truncated) {
        append(
          "\n(Results truncated: showing first $maxMatches matches." +
            " Consider using a more specific path or pattern.)"
        )
      }

      if (timedOut) {
        append("\n$timeoutNote")
      }
    }

  // Intentionally swallows IOException: unreadable and binary files are silently skipped,
  // matching Ripgrep's --no-messages behaviour.
  @Suppress("SwallowedException")
  private fun findMatchesInFile(
    file: okio.Path,
    regex: Regex,
    fileSystem: okio.FileSystem,
    maxLineLength: Int,
    deadlineNanos: Long,
  ): List<Match> =
    try {
      val mtime = fileSystem.metadata(file).lastModifiedAtMillis ?: 0L
      val content = fileSystem.source(file).buffer().use { it.readUtf8() }
      content
        .lineSequence()
        .mapIndexedNotNull { index, line ->
          val searchable = if (line.length > maxLineLength) line.substring(0, maxLineLength) else line
          val wrapper = DeadlineCheckingCharSequence(searchable, deadlineNanos)

          if (regex.containsMatchIn(wrapper)) {
            val text = if (line.length > MAX_LINE_LENGTH) line.substring(0, MAX_LINE_LENGTH) + "..." else line
            Match(path = file, lineNumber = index + 1, lineText = text, fileMtime = mtime)
          } else {
            null
          }
        }
        .toList()
    } catch (e: IOException) {
      emptyList()
    }
}
