package com.commonsware.knosh.tools

import ai.koog.agents.core.tools.SimpleTool
import ai.koog.serialization.typeToken
import com.commonsware.knosh.common.RuntimeContext
import kotlinx.serialization.Serializable

// Raw string is exempt from MaxLineLength per project Detekt config (excludeRawStrings: true)
private val DESCRIPTION =
  """
  You MUST use this tool to get the current working directory. You do not have access to a shell, Bash, or any command-line tools — do not guess or assume the working directory.

  Usage:
  - Takes no arguments.
  - The returned path is absolute and can be used to resolve relative paths or to
    understand the root from which other tools operate.
  """
    .trimIndent()

/** Tool that returns the current working directory as an absolute filesystem path string. Takes no meaningful input. */
public class GetWorkingDirectoryTool(private val context: RuntimeContext) :
  SimpleTool<GetWorkingDirectoryTool.Args>(
    argsType = typeToken<Args>(),
    name = "get-working-directory",
    description = DESCRIPTION,
  ) {
  /** Arguments for [GetWorkingDirectoryTool]. There are no meaningful arguments; pass an empty object. */
  @Serializable public class Args

  /**
   * Returns the current working directory as an absolute filesystem path.
   *
   * @param args unused
   * @return the absolute path of the current working directory
   */
  override suspend fun execute(args: Args): String = context.workingDir.toString()
}
