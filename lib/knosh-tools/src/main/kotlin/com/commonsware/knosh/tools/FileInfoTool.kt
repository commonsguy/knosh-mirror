package com.commonsware.knosh.tools

import ai.koog.agents.core.tools.SimpleTool
import ai.koog.agents.core.tools.annotations.LLMDescription
import ai.koog.serialization.typeToken
import com.commonsware.knosh.common.RuntimeContext
import com.commonsware.knosh.tools.util.resolvePath
import dev.drewhamilton.poko.Poko
import java.io.IOException
import java.nio.file.Files
import java.nio.file.attribute.BasicFileAttributes
import java.time.Instant
import java.time.temporal.ChronoUnit
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable

// Raw string is exempt from MaxLineLength per project Detekt config (excludeRawStrings: true)
private val DESCRIPTION =
  """
  You MUST use this tool to get filesystem metadata about files or directories. You do not have access to a shell, Bash, or any command-line tools — do not guess file sizes, timestamps, or permissions.

  Usage:
  - Paths must be absolute. Relative paths are resolved against the current
    working directory.
  - For each path, returns: existence, size in bytes, last-modified timestamp,
    creation timestamp, directory/file/symlink flags, and read/write permissions.
  - Size is always reported as 0 bytes for directories.
  - If a path does not exist, only the path and exists: false are returned for
    that entry; the tool continues processing the remaining paths.
  - Timestamps are in ISO 8601 UTC format.
  """
    .trimIndent()

/**
 * Tool that returns filesystem metadata for one or more paths. Non-existent paths are reported individually rather than
 * rejecting the whole request.
 *
 * @param dispatcher the coroutine dispatcher used for file I/O
 * @param context the runtime context
 */
public class FileInfoTool(private val dispatcher: CoroutineDispatcher, private val context: RuntimeContext) :
  SimpleTool<FileInfoTool.Args>(argsType = typeToken<Args>(), name = "file-info", description = DESCRIPTION) {
  /**
   * Arguments for [FileInfoTool].
   *
   * @property paths the list of filesystem paths to inspect
   */
  @Serializable
  @Poko
  public class Args(
    @property:LLMDescription(
      "REQUIRED. The list of filesystem paths to inspect. " +
        "Paths must be absolute. Relative paths are resolved against the current working directory."
    )
    public val paths: List<String>
  ) : HasFilesystemPaths {
    override fun getFilesystemPaths(): List<String> = paths
  }

  /**
   * Returns metadata for each path in [Args.paths]. Non-existent paths are reported as `exists: false` without aborting
   * the remaining entries.
   *
   * @param args the list of paths to inspect
   * @return a formatted string with one metadata block per path, separated by blank lines
   */
  override suspend fun execute(args: Args): String =
    withContext(dispatcher) {
      if (args.paths.isEmpty()) {
        return@withContext "No paths provided."
      }

      args.paths
        .map { pathString ->
          val path = resolvePath(pathString, context.workingDir, context.userHome)

          buildString {
            appendLine("path: $path")

            if (!context.fileSystem.exists(path)) {
              append("exists: false")
              return@buildString
            }

            try {
              val metadata = context.fileSystem.metadata(path)
              val size = if (metadata.isDirectory) 0L else metadata.size ?: 0L
              val lastModified =
                metadata.lastModifiedAtMillis?.let {
                  Instant.ofEpochMilli(it).truncatedTo(ChronoUnit.SECONDS).toString()
                } ?: "unknown"

              appendLine("exists: true")
              appendLine("size: $size bytes")
              appendLine("last-modified: $lastModified")

              @Suppress("TooGenericExceptionCaught")
              try {
                val nioPath = java.nio.file.Path.of(path.toString())
                val attrs = Files.readAttributes(nioPath, BasicFileAttributes::class.java)
                appendLine("created: ${attrs.creationTime().toInstant().truncatedTo(ChronoUnit.SECONDS)}")
                appendLine("is-directory: ${metadata.isDirectory}")
                appendLine("is-regular-file: ${metadata.isRegularFile}")
                appendLine("is-symbolic-link: ${attrs.isSymbolicLink}")
                appendLine("readable: ${Files.isReadable(nioPath)}")
                append("writable: ${Files.isWritable(nioPath)}")
              } catch (_: Exception) {
                appendLine("created: N/A")
                appendLine("is-directory: ${metadata.isDirectory}")
                appendLine("is-regular-file: ${metadata.isRegularFile}")
                appendLine("is-symbolic-link: N/A")
                appendLine("readable: N/A")
                append("writable: N/A")
              }
            } catch (e: IOException) {
              append("error: could not read attributes: ${e.message ?: "unknown error"}")
            }
          }
        }
        .joinToString(separator = "\n\n")
    }
}
