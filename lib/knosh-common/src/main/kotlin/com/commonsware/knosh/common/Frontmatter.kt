package com.commonsware.knosh.common

// Offsets within the frontmatter delimiters ("---" / "\n---").
private const val FRONTMATTER_SEARCH_START = 3 // skip past opening "---"
private const val FRONTMATTER_CONTENT_START = 4 // skip "---\n"
private const val FRONTMATTER_END_LENGTH = 4 // length of "\n---"

/**
 * Splits a Markdown file's content into its YAML frontmatter and the body that follows.
 *
 * @param content the raw file content
 * @return a pair of `(frontmatter, body)` if the file begins with a fenced `---` block followed by a matching closing
 *   `---` fence, or `null` otherwise
 */
public fun extractFrontmatter(content: String): Pair<String, String>? {
  if (!content.startsWith("---")) return null

  return content
    .indexOf("\n---", FRONTMATTER_SEARCH_START)
    .takeIf { it != -1 }
    ?.let { endIndex ->
      val yaml = content.substring(FRONTMATTER_CONTENT_START, endIndex).trim()
      val body = content.substring(endIndex + FRONTMATTER_END_LENGTH).trimStart('\n', '\r')
      Pair(yaml, body)
    }
}
