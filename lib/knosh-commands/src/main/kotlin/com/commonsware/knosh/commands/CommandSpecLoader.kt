package com.commonsware.knosh.commands

import com.commonsware.knosh.common.PermissionsParseException
import com.commonsware.knosh.common.extractFrontmatter
import com.commonsware.knosh.common.parsePermissionsYaml
import net.mamoe.yamlkt.Yaml
import net.mamoe.yamlkt.YamlDecodingException
import okio.FileSystem
import okio.IOException
import okio.Path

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
 * @param knownToolNames registered tool names; entries for unknown tools in `permission:` blocks are silently ignored;
 *   `null` accepts all tool names
 * @param fileSystem the [FileSystem] used to read command files; defaults to [FileSystem.SYSTEM]
 * @throws CommandLoadException if any file has a load error
 */
public fun loadCommandSpecs(
  commandsDir: Path,
  knownAgentIds: Set<String>,
  reservedNames: Set<String>,
  knownToolNames: Set<String>? = null,
  fileSystem: FileSystem = FileSystem.SYSTEM,
): List<CommandSpec> {
  if (!fileSystem.exists(commandsDir)) return emptyList()

  val files =
    fileSystem
      .list(commandsDir)
      .filter { it.name.endsWith(".md") && fileSystem.metadata(it).isRegularFile }
      .sortedBy { it.name }

  val successes = mutableListOf<CommandSpec>()
  val errors = mutableListOf<CommandLoadError>()

  files.forEach { file ->
    val name = file.name.removeSuffix(".md")

    when (val result = parseOne(name, file, knownAgentIds, reservedNames, knownToolNames, fileSystem)) {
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

private sealed interface OptionParseResult {
  /** @property spec the successfully parsed [CommandOptionSpec] */
  class Ok(val spec: CommandOptionSpec) : OptionParseResult

  /** @property error the [CommandLoadError] describing the failure */
  class Err(val error: CommandLoadError) : OptionParseResult
}

private sealed interface ValidationResult {
  class Ok : ValidationResult

  class Err(val error: CommandLoadError) : ValidationResult
}

@Suppress("ReturnCount", "UnreachableCode")
private fun parseOne(
  name: String,
  file: Path,
  knownAgentIds: Set<String>,
  reservedNames: Set<String>,
  knownToolNames: Set<String>?,
  fileSystem: FileSystem,
): ParseResult {
  if (name in reservedNames) return ParseResult.Err(CommandLoadError.DuplicateName(name))

  val content =
    try {
      fileSystem.read(file) { readUtf8() }
    } catch (e: IOException) {
      return ParseResult.Err(CommandLoadError.ReadFailed(name, e.message ?: e::class.java.simpleName))
    }

  val (frontText, body) =
    extractFrontmatter(content) ?: return ParseResult.Err(CommandLoadError.Malformed(name, "no YAML frontmatter found"))

  val frontmatter =
    try {
      Yaml.decodeFromString(CommandFrontmatter.serializer(), frontText)
    } catch (e: YamlDecodingException) {
      return ParseResult.Err(CommandLoadError.Malformed(name, e.message ?: "YAML parse failed"))
    }

  val agentId =
    frontmatter.agent?.trim()?.takeIf { it.isNotEmpty() } ?: return ParseResult.Err(CommandLoadError.MissingAgent(name))

  if (agentId !in knownAgentIds) {
    return ParseResult.Err(CommandLoadError.UnknownAgent(name, agentId))
  }

  val description = frontmatter.description?.trim()?.takeIf { it.isNotEmpty() }
  val optionsResult = parseOptions(name, frontmatter.options)
  if (optionsResult is OptionsParseResult.Err) return ParseResult.Err(optionsResult.error)
  val options = (optionsResult as OptionsParseResult.Ok).options

  val trailingArgsName = frontmatter.trailingArgsName?.trim()?.takeIf { it.isNotEmpty() }

  val trailingArgsValidation = validateTrailingArgsName(name, trailingArgsName, options)
  if (trailingArgsValidation is ValidationResult.Err) {
    return ParseResult.Err(trailingArgsValidation.error)
  }

  val outputFile = frontmatter.outputFile?.trim()?.takeIf { it.isNotEmpty() }

  val outputFileValidation = validateOutputFile(name, outputFile, options)
  if (outputFileValidation is ValidationResult.Err) {
    return ParseResult.Err(outputFileValidation.error)
  }

  val permissionsSpec =
    try {
      parsePermissionsYaml("Command '$name'", knownToolNames, Yaml.decodeYamlMapFromString(frontText))
    } catch (e: PermissionsParseException) {
      return ParseResult.Err(CommandLoadError.Malformed(name, e.message ?: "invalid permission"))
    }

  return ParseResult.Ok(
    CommandSpec(
      name,
      description,
      agentId,
      body.trim(),
      options,
      trailingArgsName,
      outputFile,
      permissionsSpec.permissions,
      permissionsSpec.externalDirectories,
    )
  )
}

private sealed interface OptionsParseResult {
  class Ok(val options: List<CommandOptionSpec>) : OptionsParseResult

  class Err(val error: CommandLoadError) : OptionsParseResult
}

private fun parseOptions(commandName: String, dtos: List<OptionEntryDto>): OptionsParseResult {
  val options = mutableListOf<CommandOptionSpec>()

  for ((index, dto) in dtos.withIndex()) {
    when (val result = parseOptionEntry(commandName, index, dto)) {
      is OptionParseResult.Ok -> options += result.spec
      is OptionParseResult.Err -> return OptionsParseResult.Err(result.error)
    }
  }

  return OptionsParseResult.Ok(options)
}

@Suppress("ReturnCount")
private fun parseOptionEntry(commandName: String, index: Int, dto: OptionEntryDto): OptionParseResult {
  val label = "option ${index + 1} ('${dto.name}')"

  if (dto.name == "__extra") {
    return OptionParseResult.Err(
      CommandLoadError.Malformed(
        commandName,
        "$label: option name '__extra' is reserved for trailing positional arguments",
      )
    )
  }

  val optionType =
    when (dto.type.trim().lowercase()) {
      "string" -> OptionType.StringType
      "int" -> OptionType.IntType
      "float" -> OptionType.FloatType
      "boolean" -> OptionType.BooleanFlagType
      "choice" -> {
        val choices = dto.choices?.filter { it.isNotBlank() }
        if (choices.isNullOrEmpty()) {
          return OptionParseResult.Err(
            CommandLoadError.Malformed(commandName, "$label: 'choice' type requires a non-empty 'choices' list")
          )
        }
        OptionType.ChoiceType(choices)
      }
      "file" -> OptionType.FileType
      else ->
        return OptionParseResult.Err(CommandLoadError.Malformed(commandName, "$label: unknown type '${dto.type}'"))
    }

  return OptionParseResult.Ok(CommandOptionSpec(dto.name, dto.help, optionType, dto.required, dto.multiple))
}

private fun validateTrailingArgsName(
  name: String,
  trailingArgsName: String?,
  options: List<CommandOptionSpec>,
): ValidationResult {
  if (trailingArgsName != null) {
    val optionNames = options.map { it.name }.toSet()

    if (trailingArgsName in optionNames) {
      return ValidationResult.Err(
        CommandLoadError.Malformed(
          name,
          "trailingArgsName '$trailingArgsName' conflicts with the declared option name '$trailingArgsName'",
        )
      )
    }
  }
  return ValidationResult.Ok()
}

private fun validateOutputFile(name: String, outputFile: String?, options: List<CommandOptionSpec>): ValidationResult {
  if (outputFile != null) {
    val isMultipleName = options.any { it.multiple && it.name == outputFile }
    val isMustache = outputFile.contains("{{")

    if (!isMultipleName && !isMustache) {
      return ValidationResult.Err(
        CommandLoadError.Malformed(
          name,
          "outputFile '$outputFile' must either match a multiple option name or be a Mustache template containing '{{'",
        )
      )
    }
  }
  return ValidationResult.Ok()
}
