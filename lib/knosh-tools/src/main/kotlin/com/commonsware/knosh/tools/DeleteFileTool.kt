package com.commonsware.knosh.tools

import ai.koog.agents.core.tools.SimpleTool
import ai.koog.agents.core.tools.annotations.LLMDescription
import ai.koog.serialization.typeToken
import com.commonsware.knosh.common.RuntimeContext
import com.commonsware.knosh.tools.util.resolvePath
import dev.drewhamilton.poko.Poko
import java.io.IOException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import okio.Path

// Raw string is exempt from MaxLineLength per project Detekt config (excludeRawStrings: true)
private val DESCRIPTION =
  """
  You MUST use this tool when you need to delete files from the filesystem. You do not have access to a shell, Bash, or any command-line tools — do not attempt to delete files by any other means.

  Usage:
  - All paths must point to existing files. If any path does not exist or points
    to a directory, the entire request is rejected and nothing is deleted.
  - Paths must be absolute. Relative paths are resolved against the current
    working directory.
  - If a file cannot be deleted (e.g. due to permissions), the failure is noted
    and the tool continues deleting the remaining files. All failures are reported.
  - This tool does NOT support deleting directories — only files.
  """
    .trimIndent()

/**
 * Tool that deletes one or more files. All paths are validated before any deletion is attempted; if any path does not
 * exist or points to a directory the entire request is rejected. Individual deletion failures are reported but do not
 * stop the remaining deletions.
 *
 * @param dispatcher the coroutine dispatcher used for file I/O
 * @param context the runtime context
 */
public class DeleteFileTool(private val dispatcher: CoroutineDispatcher, private val context: RuntimeContext) :
  SimpleTool<DeleteFileTool.Args>(argsType = typeToken<Args>(), name = "delete-file", description = DESCRIPTION) {

  /**
   * Arguments for [DeleteFileTool].
   *
   * @property paths the list of absolute paths of the files to delete
   */
  @Serializable
  @Poko
  public class Args(
    @property:LLMDescription(
      "REQUIRED. The list of absolute paths of the files to delete. " +
        "All paths must point to existing files. " +
        "If any path does not exist or points to a directory, the entire request is rejected."
    )
    public val paths: List<String>
  ) : HasFilesystemPaths {
    override fun getFilesystemPaths(): List<String> = paths
  }

  /**
   * Validates then deletes the files at [Args.paths]. Returns a success message, a validation error listing all invalid
   * paths, or a partial-failure message naming any files that could not be deleted.
   *
   * @param args the list of file paths to delete
   * @return a message describing the outcome of the operation
   */
  override suspend fun execute(args: Args): String =
    withContext(dispatcher) {
      if (args.paths.isEmpty()) {
        return@withContext "No paths provided."
      }

      val resolvedPaths = args.paths.map { resolvePath(it, context.workingDir, context.userHome) }
      val doesNotExist = resolvedPaths.filter { !context.fileSystem.exists(it) }
      val isDirectory = resolvedPaths.filter {
        context.fileSystem.exists(it) && context.fileSystem.metadata(it).isDirectory
      }

      if (doesNotExist.isNotEmpty() || isDirectory.isNotEmpty()) {
        return@withContext buildString {
            appendLine("Cannot delete: the following paths are not files:")

            for (path in doesNotExist) {
              appendLine("  - $path (does not exist)")
            }

            for (path in isDirectory) {
              appendLine("  - $path (is a directory)")
            }
          }
          .trimEnd()
      }

      val failures = linkedMapOf<Path, String>()

      for (path in resolvedPaths) {
        try {
          context.fileSystem.delete(path)
        } catch (e: IOException) {
          failures[path] = e.message ?: "unknown error"
        } catch (e: SecurityException) {
          failures[path] = e.message ?: "permission denied"
        }
      }

      val deleted = resolvedPaths.size - failures.size

      if (failures.isEmpty()) {
        "Deleted $deleted file(s) successfully."
      } else {
        buildString {
            append("Deleted $deleted file(s) successfully. ")
            appendLine("Failed to delete ${failures.size} file(s):")

            for ((path, reason) in failures) {
              appendLine("  - $path: $reason")
            }
          }
          .trimEnd()
      }
    }
}
