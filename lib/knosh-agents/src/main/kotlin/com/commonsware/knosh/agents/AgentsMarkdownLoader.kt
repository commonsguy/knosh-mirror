package com.commonsware.knosh.agents

import com.commonsware.knosh.common.extractFrontmatter
import okio.FileSystem
import okio.Path

private const val AGENTS_MARKDOWN_FILENAME = "AGENTS.md"
private const val SYSTEM_PROMPT_SEPARATOR = "\n---\n"

/**
 * Reads `AGENTS.md` files from the global config directory and the current working directory, strips any YAML
 * frontmatter, and returns the non-blank bodies in that order.
 *
 * @param configDir the global Knosh config directory (e.g. `~/.config/knosh`)
 * @param workingDir the current working directory
 * @param fileSystem the [FileSystem] to use; defaults to [FileSystem.SYSTEM]
 * @return a list of non-blank `AGENTS.md` bodies, global first then local; may be empty
 */
internal fun loadAgentsMarkdown(
  configDir: Path,
  workingDir: Path,
  fileSystem: FileSystem = FileSystem.SYSTEM,
): List<String> {
  val candidates = listOf(configDir, workingDir)

  return candidates.mapNotNull { dir ->
    val file = dir / AGENTS_MARKDOWN_FILENAME

    if (!fileSystem.exists(file)) return@mapNotNull null

    val content = fileSystem.read(file) { readUtf8() }
    val body = extractFrontmatter(content)?.second ?: content

    body.trim().takeIf { it.isNotBlank() }
  }
}

/**
 * Assembles a final system prompt by joining non-blank parts with a horizontal rule separator.
 *
 * @param parts the list of system prompt parts; blank parts are ignored
 * @return the assembled system prompt, or an empty string if all parts are blank
 */
internal fun assembleSystemPrompt(parts: List<String>): String =
  parts.filter { it.isNotBlank() }.joinToString(SYSTEM_PROMPT_SEPARATOR)
