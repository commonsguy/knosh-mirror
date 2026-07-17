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
private const val MAX_LINE_LENGTH = 2000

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
 */
public class GrepTool(
  private val dispatcher: CoroutineDispatcher,
  private val context: RuntimeContext,
  private val maxMatches: Int = DEFAULT_MATCH_LIMIT,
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

  override fun withLimits(limits: ToolLimits): Tool<*, *> = GrepTool(dispatcher, context, limits.grepMaxMatches)

  private data class Match(val path: okio.Path, val lineNumber: Int, val lineText: String, val fileMtime: Long)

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
      val cap = maxMatches + 1
      val collected =
        walkMatchingFiles(root, args.include, context.fileSystem)
          .flatMap { findMatchesInFile(it, regex, context.fileSystem).asSequence() }
          .take(cap)
          .toList()
      val truncated = collected.size > maxMatches
      val matches = if (truncated) collected.take(maxMatches) else collected
      val sorted = matches.sortedWith(compareByDescending<Match> { it.fileMtime }.thenBy { it.lineNumber })

      if (sorted.isEmpty()) {
        "No matches found"
      } else {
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
        }
      }
    }

  // Intentionally swallows IOException: unreadable and binary files are silently skipped,
  // matching Ripgrep's --no-messages behaviour.
  @Suppress("SwallowedException")
  private fun findMatchesInFile(file: okio.Path, regex: Regex, fileSystem: okio.FileSystem): List<Match> =
    try {
      val mtime = fileSystem.metadata(file).lastModifiedAtMillis ?: 0L
      val content = fileSystem.source(file).buffer().use { it.readUtf8() }
      content
        .lineSequence()
        .mapIndexedNotNull { index, line ->
          if (regex.containsMatchIn(line)) {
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
