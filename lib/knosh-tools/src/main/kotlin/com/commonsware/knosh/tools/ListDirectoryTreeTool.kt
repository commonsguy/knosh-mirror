package com.commonsware.knosh.tools

import ai.koog.agents.core.tools.SimpleTool
import ai.koog.agents.core.tools.annotations.LLMDescription
import ai.koog.agents.core.tools.validate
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
  You MUST use this tool to list the contents of a directory as a tree. You do not have access to a shell, Bash, or any command-line tools — do not guess directory contents.

  Usage:
  - path must be absolute. Relative paths are resolved against the current
    working directory.
  - depth controls how many levels below the root are expanded:
    0 = immediate children only, 1 = children and their children, etc.
    Defaults to 3 if not specified.
  - Directories are shown with a trailing '/'.
  - Entries within each directory are sorted alphabetically.
  - Throws if the path does not exist or is not a directory.
  """
    .trimIndent()

/**
 * Tool that lists the directory tree for a given path up to the specified depth. Throws for non-existent paths,
 * non-directory paths, and negative depth values.
 *
 * @param dispatcher the coroutine dispatcher used for file I/O
 * @param context the runtime context
 */
public class ListDirectoryTreeTool(private val dispatcher: CoroutineDispatcher, private val context: RuntimeContext) :
  SimpleTool<ListDirectoryTreeTool.Args>(
    argsType = typeToken<Args>(),
    name = "list-directory-tree",
    description = DESCRIPTION,
  ) {

  /**
   * Arguments for [ListDirectoryTreeTool].
   *
   * @property path the directory path to list
   * @property depth how many levels below the root to expand; must be non-negative; defaults to 3
   */
  @Serializable
  @Poko
  public class Args(
    @property:LLMDescription(
      "REQUIRED. The path of the directory to list. " +
        "Must be absolute. Relative paths are resolved against the current working directory."
    )
    public val path: String,
    @property:LLMDescription(
      "OPTIONAL. How many levels below the root to expand. " +
        "0 = immediate children only, 1 = children and their children, etc. Defaults to 3."
    )
    public val depth: Int = 3,
  ) : HasFilesystemPaths {
    override fun getFilesystemPaths(): List<String> = listOf(path)
  }

  /**
   * Returns the directory tree rooted at [Args.path] up to [Args.depth] levels deep.
   *
   * @param args the directory path and depth
   * @return an indented plain-text tree
   * @throws ToolException.ValidationFailure if the path does not exist, is not a directory, or depth is negative
   */
  override suspend fun execute(args: Args): String =
    withContext(dispatcher) {
      val root = resolvePath(args.path, context.workingDir, context.userHome)

      validate(context.fileSystem.exists(root)) { "Path does not exist: $root" }
      validate(context.fileSystem.metadata(root).isDirectory) { "Path is not a directory: $root" }
      validate(args.depth >= 0) { "Depth must be non-negative: ${args.depth}" }

      buildString {
          append("${root.name}/\n")
          renderChildren(root, indentLevel = 1, remainingDepth = args.depth)
        }
        .trimEnd()
    }

  private fun StringBuilder.renderChildren(dir: Path, indentLevel: Int, remainingDepth: Int) {
    val indent = "  ".repeat(indentLevel)
    val children =
      try {
        context.fileSystem.list(dir).sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.name })
      } catch (e: IOException) {
        append("${indent}[error listing directory: ${e.message ?: "unknown error"}]\n")
        emptyList()
      }

    for (child in children) {
      if (context.fileSystem.metadata(child).isDirectory) {
        append("$indent${child.name}/\n")

        if (remainingDepth > 0) {
          renderChildren(child, indentLevel + 1, remainingDepth - 1)
        }
      } else {
        append("$indent${child.name}\n")
      }
    }
  }
}
