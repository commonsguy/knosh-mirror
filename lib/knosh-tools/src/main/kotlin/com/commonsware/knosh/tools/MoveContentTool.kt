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

// Raw string is exempt from MaxLineLength per project Detekt config (excludeRawStrings: true)
private val DESCRIPTION =
  """
  You MUST use this tool to move or rename files and directories. You do not have access to a shell, Bash, or any command-line tools — do not attempt to move or rename files by any other means.

  Usage:
  - Both paths must be absolute. Relative paths are resolved against the
    current working directory.
  - If the destination parent directory does not exist, the tool attempts to
    create it. An error is returned if creation fails.
  - The tool fails if something already exists at the destination path.
  - Cross-device directory moves are not supported and will return an error.
  """
    .trimIndent()

/**
 * Tool that moves or renames a file or directory from one path to another, creating the destination parent directory if
 * it does not already exist.
 *
 * @param dispatcher the coroutine dispatcher used for file I/O
 * @param context the runtime context
 */
public class MoveContentTool(private val dispatcher: CoroutineDispatcher, private val context: RuntimeContext) :
  SimpleTool<MoveContentTool.Args>(argsType = typeToken<Args>(), name = "move-content", description = DESCRIPTION) {

  /**
   * Arguments for [MoveContentTool].
   *
   * @property sourcePath the absolute path of the file or directory to move or rename
   * @property destinationPath the absolute path to move the content to
   */
  @Serializable
  @Poko
  public class Args(
    @property:LLMDescription("REQUIRED. The absolute path of the file or directory to move or rename.")
    public val sourcePath: String,
    @property:LLMDescription(
      "REQUIRED. The absolute path of the destination. " +
        "If the destination parent directory does not exist, the tool will attempt to create it."
    )
    public val destinationPath: String,
  ) : HasFilesystemPaths {
    override fun getFilesystemPaths(): List<String> = listOf(sourcePath, destinationPath)
  }

  /**
   * Moves or renames the file or directory at [Args.sourcePath] to [Args.destinationPath]. Creates the destination
   * parent directory if needed.
   *
   * @param args the source and destination paths
   * @return a success message, or an error message describing why the move could not be completed
   */
  override suspend fun execute(args: Args): String =
    withContext(dispatcher) {
      val source = resolvePath(args.sourcePath, context.workingDir)
      val destination = resolvePath(args.destinationPath, context.workingDir)

      if (source == destination) {
        return@withContext "Source and destination are the same path: $source"
      }

      if (!context.fileSystem.exists(source)) {
        return@withContext "Path does not exist: $source"
      }

      val destParent = destination.parent

      if (destParent != null && !context.fileSystem.exists(destParent)) {
        try {
          context.fileSystem.createDirectories(destParent)
        } catch (e: IOException) {
          return@withContext "Could not create destination directory: $destParent (${e.message})"
        }
      }

      if (context.fileSystem.exists(destination)) {
        return@withContext "A file or directory already exists at the destination: $destination"
      }

      context.fileSystem.atomicMove(source, destination)
      "Moved successfully."
    }
}
