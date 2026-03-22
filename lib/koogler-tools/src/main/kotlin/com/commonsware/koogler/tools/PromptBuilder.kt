package com.commonsware.koogler.tools

/**
 * Assembles a multi-line prompt from discrete pieces of text.
 *
 * Each call to [appendLine] adds one line to the prompt. Call [build] to produce the final string with lines joined by
 * newlines.
 */
public class PromptBuilder {
  private val parts = mutableListOf<String>()

  /**
   * Appends a line of text to the prompt.
   *
   * @param text the text to append as a new line
   * @return this builder, for chaining
   */
  public fun appendLine(text: String): PromptBuilder {
    parts += text
    return this
  }

  /**
   * Builds and returns the assembled prompt.
   *
   * @return the prompt with all lines joined by newline characters
   */
  public fun build(): String = parts.joinToString("\n")
}
