package com.commonsware.koogler.tools

import ai.koog.agents.core.tools.Tool
import ai.koog.agents.core.tools.annotations.LLMDescription
import ai.koog.serialization.typeToken
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.exists
import kotlin.io.path.isDirectory
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable

// Raw string is exempt from MaxLineLength per project Detekt config (excludeRawStrings: true)
private val DESCRIPTION =
  """
  Deletes one or more files given a list of paths.

  Usage:
  - All paths must point to existing files. If any path does not exist or points
    to a directory, the entire request is rejected and nothing is deleted.
  - Paths should be absolute. Relative paths are resolved against the current
    working directory.
  - If a file cannot be deleted (e.g. due to permissions), the failure is noted
    and the tool continues deleting the remaining files. All failures are reported.
  - This tool does not support deleting directories.
  """
    .trimIndent()

/**
 * Tool that deletes one or more files. All paths are validated before any deletion is attempted; if any path does not
 * exist or points to a directory the entire request is rejected. Individual deletion failures are reported but do not
 * stop the remaining deletions.
 *
 * @param dispatcher the coroutine dispatcher used for file I/O
 */
public class DeleteFileTool(private val dispatcher: CoroutineDispatcher) :
  Tool<DeleteFileTool.Args, String>(
    argsType = typeToken<Args>(),
    resultType = typeToken<String>(),
    name = "delete-file",
    description = DESCRIPTION,
  ) {

  /**
   * Arguments for [DeleteFileTool].
   *
   * @property paths the list of absolute paths of the files to delete
   */
  @Serializable
  public data class Args(
    @property:LLMDescription(
      "The list of absolute paths of the files to delete. " +
        "All paths must point to existing files. " +
        "If any path does not exist or points to a directory, the entire request is rejected."
    )
    val paths: List<String>
  )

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

      val resolvedPaths = args.paths.map { resolve(it) }
      val doesNotExist = resolvedPaths.filter { !it.exists() }
      val isDirectory = resolvedPaths.filter { it.exists() && it.isDirectory() }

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
          Files.delete(path)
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

  private fun resolve(pathString: String): Path {
    val path = Path.of(pathString)

    return if (path.isAbsolute) path else Path.of(System.getProperty("user.dir")).resolve(path)
  }
}
