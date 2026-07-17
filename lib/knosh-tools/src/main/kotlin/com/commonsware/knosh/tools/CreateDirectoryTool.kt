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
  You MUST use this tool when you need to create directories on the filesystem. You do not have access to a shell, Bash, or any command-line tools — do not attempt to create directories by any other means.

  Usage:
  - Parent directories are created automatically as needed (equivalent to `mkdir -p`).
  - Paths must be absolute. Relative paths are resolved against the current
    working directory.
  - If a directory already exists at a given path, that path is treated as a
    success (idempotent).
  - If a directory cannot be created (e.g. due to permissions), the failure is
    noted and the tool continues with the remaining paths. All failures are
    reported.
  """
    .trimIndent()

/**
 * Tool that creates one or more directories, including all required parent directories. Each path is attempted
 * independently; failures are reported but do not stop the remaining creations.
 *
 * @param dispatcher the coroutine dispatcher used for file I/O
 * @param context the runtime context
 */
public class CreateDirectoryTool(private val dispatcher: CoroutineDispatcher, private val context: RuntimeContext) :
  SimpleTool<CreateDirectoryTool.Args>(
    argsType = typeToken<Args>(),
    name = "create-directory",
    description = DESCRIPTION,
  ) {

  /**
   * Arguments for [CreateDirectoryTool].
   *
   * @property paths the list of filesystem paths at which to create directories
   */
  @Serializable
  @Poko
  public class Args(
    @property:LLMDescription(
      "REQUIRED. The list of filesystem paths at which to create directories. " +
        "Paths must be absolute. Relative paths are resolved against the current working directory. " +
        "Parent directories are created automatically."
    )
    public val paths: List<String>
  ) : HasFilesystemPaths {
    override fun getFilesystemPaths(): List<String> = paths
  }

  /**
   * Creates directories at [Args.paths], including all required parent directories. Returns a success message, an
   * empty-list error, or a partial-failure message naming any directories that could not be created.
   *
   * @param args the list of directory paths to create
   * @return a message describing the outcome of the operation
   */
  override suspend fun execute(args: Args): String =
    withContext(dispatcher) {
      if (args.paths.isEmpty()) {
        return@withContext "No paths provided."
      }

      val resolvedPaths = args.paths.map { resolvePath(it, context.workingDir, context.userHome) }
      val failures = linkedMapOf<Path, String>()

      for (path in resolvedPaths) {
        try {
          context.fileSystem.createDirectories(path)
        } catch (e: IOException) {
          failures[path] = e.message ?: "unknown error"
        } catch (e: SecurityException) {
          failures[path] = e.message ?: "permission denied"
        }
      }

      val created = resolvedPaths.size - failures.size

      if (failures.isEmpty()) {
        "Created $created director${if (created == 1) "y" else "ies"} successfully."
      } else {
        buildString {
            append("Created $created director${if (created == 1) "y" else "ies"} successfully. ")
            appendLine("Failed to create ${failures.size} director${if (failures.size == 1) "y" else "ies"}:")

            for ((path, reason) in failures) {
              appendLine("  - $path: $reason")
            }
          }
          .trimEnd()
      }
    }
}
