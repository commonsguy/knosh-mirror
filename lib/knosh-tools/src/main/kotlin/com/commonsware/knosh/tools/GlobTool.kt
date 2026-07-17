package com.commonsware.knosh.tools

import ai.koog.agents.core.tools.SimpleTool
import ai.koog.agents.core.tools.Tool
import ai.koog.agents.core.tools.annotations.LLMDescription
import ai.koog.agents.core.tools.validate
import ai.koog.serialization.typeToken
import com.commonsware.knosh.common.RuntimeContext
import com.commonsware.knosh.tools.util.resolveSearchRoot
import com.commonsware.knosh.tools.util.walkMatchingFiles
import dev.drewhamilton.poko.Poko
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable

private const val DEFAULT_RESULT_LIMIT = 100

private fun truncationNote(maxFiles: Int): String =
  "(Results are truncated: showing first $maxFiles results. Consider using a more specific path or pattern.)"

// Raw string is exempt from MaxLineLength per project Detekt config (excludeRawStrings: true)
private fun describeGlob(maxFiles: Int): String =
  """
  You MUST use this tool to find files by name or glob pattern. You do not have access to a shell, Bash, or any command-line tools — do not guess file paths.

  Usage:
  - Pattern uses Java glob syntax: * matches within a single directory level,
    ** matches across directory separators, ? matches any single character,
    and [...] matches character classes
  - Note: **/*.ext requires at least one directory separator before the filename;
    use *.ext to match files directly in the search root
  - Only files are returned; directories are never included in results
  - Results are sorted by modification time (most recent first)
  - Returns at most $maxFiles results; if more matches exist, a truncation note is appended
  - Returns "No files found" if nothing matches the pattern
  """
    .trimIndent()

/**
 * Tool that walks a directory tree and returns files matching a glob pattern, sorted by modification time (most recent
 * first).
 *
 * @param dispatcher the coroutine dispatcher used for file I/O
 * @param context the runtime context
 * @param maxFiles the maximum number of files to return before the result list is truncated; defaults to 100
 */
public class GlobTool(
  private val dispatcher: CoroutineDispatcher,
  private val context: RuntimeContext,
  private val maxFiles: Int = DEFAULT_RESULT_LIMIT,
) :
  SimpleTool<GlobTool.Args>(argsType = typeToken<Args>(), name = "glob", description = describeGlob(maxFiles)),
  LimitConfigurable {
  /**
   * Arguments for [GlobTool].
   *
   * @property pattern the glob pattern to match files against
   * @property path the directory to search; defaults to the current working directory
   */
  @Serializable
  @Poko
  public class Args(
    @property:LLMDescription("REQUIRED. The glob pattern to match files against.") public val pattern: String,
    @property:LLMDescription(
      "OPTIONAL. The directory to search in. Defaults to the current working directory. " +
        "IMPORTANT: Omit this field to use the default directory. " +
        "DO NOT enter \"undefined\" or \"null\" — simply omit it for the default behavior. " +
        "Must be a valid directory path if provided."
    )
    public val path: String? = null,
  ) : HasFilesystemPaths {
    override fun getFilesystemPaths(): List<String> = listOfNotNull(path)
  }

  override fun withLimits(limits: ToolLimits): Tool<*, *> = GlobTool(dispatcher, context, limits.globMaxFiles)

  /**
   * Finds files under the search root that match [Args.pattern], sorted by modification time descending (most recent
   * first).
   *
   * @param args the pattern and optional search root
   * @return newline-separated absolute file paths, or `"No files found"` if nothing matches
   */
  override suspend fun execute(args: Args): String =
    withContext(dispatcher) {
      val root = resolveSearchRoot(args.path, context.workingDir, context.userHome)

      validate(context.fileSystem.exists(root)) { "Path does not exist: $root" }
      validate(context.fileSystem.metadata(root).isDirectory) { "Path is not a directory: $root" }
      val cap = maxFiles + 1
      val candidates = walkMatchingFiles(root, args.pattern, context.fileSystem).take(cap).toList()
      val truncated = candidates.size > maxFiles
      val files = if (truncated) candidates.take(maxFiles) else candidates
      val sorted = files.sortedByDescending { context.fileSystem.metadata(it).lastModifiedAtMillis ?: 0L }

      if (sorted.isEmpty()) {
        "No files found"
      } else {
        sorted.joinToString("\n") { it.toString() } + (if (truncated) "\n\n${truncationNote(maxFiles)}" else "")
      }
    }
}
