package com.commonsware.koogler.tools

import ai.koog.agents.core.tools.Tool
import ai.koog.agents.core.tools.annotations.LLMDescription
import ai.koog.serialization.typeToken
import kotlinx.serialization.Serializable

// Raw string is exempt from MaxLineLength per project Detekt config (excludeRawStrings: true)
private val DESCRIPTION =
  """
  Returns the current working directory as an absolute filesystem path.

  Usage:
  - Takes no arguments.
  - The returned path can be used to resolve relative paths or to understand
    the root from which other tools operate.
  """
    .trimIndent()

/** Tool that returns the current working directory as an absolute filesystem path string. Takes no meaningful input. */
public class GetWorkingDirectoryTool :
  Tool<GetWorkingDirectoryTool.Args, String>(
    argsType = typeToken<Args>(),
    resultType = typeToken<String>(),
    name = "get-working-directory",
    description = DESCRIPTION,
  ) {

  /** Arguments for [GetWorkingDirectoryTool]. There are no meaningful arguments; pass an empty object. */
  @Serializable
  public data class Args(@property:LLMDescription("Unused. Pass an empty object: {}") val unused: String = "")

  /**
   * Returns the current working directory as an absolute filesystem path.
   *
   * @param args unused
   * @return the absolute path of the current working directory
   */
  override suspend fun execute(args: Args): String = System.getProperty("user.dir")
}
