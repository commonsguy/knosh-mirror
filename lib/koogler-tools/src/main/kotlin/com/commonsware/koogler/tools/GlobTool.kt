package com.commonsware.koogler.tools

import ai.koog.agents.core.tools.Tool
import ai.koog.agents.core.tools.annotations.LLMDescription
import ai.koog.serialization.typeToken
import java.nio.file.FileSystems
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.exists
import kotlin.io.path.isDirectory
import kotlin.io.path.isRegularFile
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable

private const val RESULT_LIMIT = 100
private const val TRUNCATION_NOTE =
  "(Results are truncated: showing first $RESULT_LIMIT results. Consider using a more specific path or pattern.)"

// Raw string is exempt from MaxLineLength per project Detekt config (excludeRawStrings: true)
private val DESCRIPTION =
  """
  Find files matching a glob pattern, sorted by modification time (most recent first).

  - Pattern uses Java glob syntax: * matches within a single directory level,
    ** matches across directory separators, ? matches any single character,
    and [...] matches character classes
  - Note: **/*.ext requires at least one directory separator before the filename;
    use *.ext to match files directly in the search root
  - Path is optional; if omitted, the current working directory is used
  - Only files are returned; directories are never included in results
  - Returns at most $RESULT_LIMIT results; if more matches exist, a truncation note is appended
  - Returns "No files found" if nothing matches the pattern
  """
    .trimIndent()

/**
 * Tool that walks a directory tree and returns files matching a glob pattern, sorted by modification time (most recent
 * first).
 *
 * @param dispatcher the coroutine dispatcher used for file I/O
 */
public class GlobTool(private val dispatcher: CoroutineDispatcher) :
  Tool<GlobTool.Args, String>(
    argsType = typeToken<Args>(),
    resultType = typeToken<String>(),
    name = "glob",
    description = DESCRIPTION,
  ) {

  /**
   * Arguments for [GlobTool].
   *
   * @property pattern the glob pattern to match files against
   * @property path the directory to search; defaults to the current working directory
   */
  @Serializable
  public data class Args(
    @property:LLMDescription("The glob pattern to match files against") val pattern: String,
    @property:LLMDescription(
      "The directory to search in. If not specified, the current working directory will be used. " +
        "IMPORTANT: Omit this field to use the default directory. " +
        "DO NOT enter \"undefined\" or \"null\" — simply omit it for the default behavior. " +
        "Must be a valid directory path if provided."
    )
    val path: String? = null,
  )

  /**
   * Finds files under the search root that match [Args.pattern], sorted by modification time descending (most recent
   * first).
   *
   * @param args the pattern and optional search root
   * @return newline-separated absolute file paths, or `"No files found"` if nothing matches
   */
  override suspend fun execute(args: Args): String =
    withContext(dispatcher) {
      val cwd = Path.of(System.getProperty("user.dir"))
      val root = args.path?.let { Path.of(it) }?.let { if (it.isAbsolute) it else cwd.resolve(it) } ?: cwd

      require(root.exists()) { "Path does not exist: $root" }
      require(root.isDirectory()) { "Path is not a directory: $root" }

      val matcher = FileSystems.getDefault().getPathMatcher("glob:${args.pattern}")
      val cap = RESULT_LIMIT + 1
      val candidates =
        Files.walk(root).use { stream ->
          stream
            .filter { it != root && it.isRegularFile() }
            .filter { matcher.matches(root.relativize(it)) }
            .limit(cap.toLong())
            .toList()
        }
      val truncated = candidates.size > RESULT_LIMIT
      val files = if (truncated) candidates.take(RESULT_LIMIT) else candidates
      val sorted = files.sortedByDescending { Files.getLastModifiedTime(it) }

      if (sorted.isEmpty()) {
        "No files found"
      } else {
        buildString {
          append(sorted.joinToString("\n") { it.toString() })
          if (truncated) {
            append("\n\n")
            append(TRUNCATION_NOTE)
          }
        }
      }
    }
}
