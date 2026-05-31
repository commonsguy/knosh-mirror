package com.commonsware.knosh.commands

import com.commonsware.knosh.common.extractFrontmatter
import java.io.IOException
import java.nio.file.Path
import kotlin.io.path.exists
import kotlin.io.path.isRegularFile
import kotlin.io.path.listDirectoryEntries
import kotlin.io.path.nameWithoutExtension
import kotlin.io.path.readText
import net.mamoe.yamlkt.Yaml
import net.mamoe.yamlkt.YamlDecodingException

/**
 * Loads file-defined commands from [commandsDir], validating each against [knownAgentIds] and [reservedNames].
 *
 * Returns an empty list when [commandsDir] does not exist. Returns a list sorted by command name when all files are
 * valid. Throws [CommandLoadException] carrying every error when one or more files are invalid; all files are always
 * processed so that every error is reported at once.
 *
 * @param commandsDir the directory to scan for `*.md` command files
 * @param knownAgentIds the set of valid agent IDs; each file's `agent` frontmatter value is checked against this set
 * @param reservedNames command names that must not be used by file-defined commands (e.g. built-in command names)
 * @throws CommandLoadException if any file has a load error
 */
public fun loadCommandSpecs(
  commandsDir: Path,
  knownAgentIds: Set<String>,
  reservedNames: Set<String>,
): List<CommandSpec> {
  if (!commandsDir.exists()) return emptyList()

  val files =
    commandsDir.listDirectoryEntries("*.md").filter { it.isRegularFile() }.sortedBy { it.nameWithoutExtension }

  val successes = mutableListOf<CommandSpec>()
  val errors = mutableListOf<CommandLoadError>()

  files.forEach { file ->
    val name = file.nameWithoutExtension

    when (val result = parseOne(name, file, knownAgentIds, reservedNames)) {
      is ParseResult.Ok -> successes.add(result.command)
      is ParseResult.Err -> errors.add(result.error)
    }
  }

  if (errors.isNotEmpty()) throw CommandLoadException(errors)

  return successes
}

private sealed interface ParseResult {
  class Ok(val command: CommandSpec) : ParseResult

  class Err(val error: CommandLoadError) : ParseResult
}

@Suppress("ReturnCount")
private fun parseOne(name: String, file: Path, knownAgentIds: Set<String>, reservedNames: Set<String>): ParseResult {
  if (name in reservedNames) return ParseResult.Err(CommandLoadError.DuplicateName(name))

  val content =
    try {
      file.readText()
    } catch (e: IOException) {
      return ParseResult.Err(CommandLoadError.ReadFailed(name, e.message ?: e::class.java.simpleName))
    }

  val (frontText, body) =
    extractFrontmatter(content) ?: return ParseResult.Err(CommandLoadError.Malformed(name, "no YAML frontmatter found"))

  val yamlMap =
    try {
      Yaml.decodeYamlMapFromString(frontText)
    } catch (e: YamlDecodingException) {
      return ParseResult.Err(CommandLoadError.Malformed(name, e.message ?: "YAML parse failed"))
    }

  val agentValue = yamlMap["agent"]?.toString()?.trim() ?: return ParseResult.Err(CommandLoadError.MissingAgent(name))

  if (agentValue !in knownAgentIds) {
    return ParseResult.Err(CommandLoadError.UnknownAgent(name, agentValue))
  }

  val description = yamlMap["description"]?.toString()?.trim()?.takeIf { it.isNotEmpty() }

  return ParseResult.Ok(CommandSpec(name, description, agentValue, body.trim()))
}
