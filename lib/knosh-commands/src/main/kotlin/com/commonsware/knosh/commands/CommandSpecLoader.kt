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
 * @param userHome the user home directory string used for `~` expansion in external-directory patterns; defaults to the
 *   current `user.home` system property
 * @throws CommandLoadException if any file has a load error
 */
public fun loadCommandSpecs(
  commandsDir: Path,
  knownAgentIds: Set<String>,
  reservedNames: Set<String>,
  knownToolNames: Set<String>? = null,
  fileSystem: FileSystem = FileSystem.SYSTEM,
  userHome: String = System.getProperty("user.home"),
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

    when (val result = parseOne(name, file, knownAgentIds, reservedNames, knownToolNames, fileSystem, userHome)) {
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

private data class CommandStructure(
  val options: List<CommandOptionSpec>,
  val trailingArgsName: String?,
  val outputFile: String?,
  val temperature: Double?,
  val parallel: Int?,
)

private sealed interface StructureResult {
  class Ok(val structure: CommandStructure) : StructureResult

  class Err(val error: CommandLoadError) : StructureResult
}

private const val PARALLEL_MAX = 32

/**
 * Trims [this] and returns the result, or `null` when it is `null` or blank after trimming. Written with [let] rather
 * than a chained `?.trim()?.takeIf { ... }` so there is no unreachable null-branch after the non-null [String.trim]
 * result.
 *
 * @return the trimmed value, or `null` when [this] is `null` or blank
 * @receiver the raw frontmatter string value, or `null` when the key is absent
 */
private fun String?.trimToNull(): String? = this?.let { it.trim().takeIf { trimmed -> trimmed.isNotEmpty() } }

@Suppress("ReturnCount", "UnreachableCode")
private fun parseOne(
  name: String,
  file: Path,
  knownAgentIds: Set<String>,
  reservedNames: Set<String>,
  knownToolNames: Set<String>?,
  fileSystem: FileSystem,
  userHome: String,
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

  val agentId = frontmatter.agent.trimToNull()

  if (agentId != null && agentId !in knownAgentIds) {
    return ParseResult.Err(CommandLoadError.UnknownAgent(name, agentId))
  }

  val description = frontmatter.description.trimToNull()
  val structureResult = parseStructure(name, frontmatter)
  if (structureResult is StructureResult.Err) return ParseResult.Err(structureResult.error)
  val structure = (structureResult as StructureResult.Ok).structure

  val permissionsSpec =
    try {
      parsePermissionsYaml("Command '$name'", knownToolNames, Yaml.decodeYamlMapFromString(frontText), userHome)
    } catch (e: PermissionsParseException) {
      return ParseResult.Err(CommandLoadError.Malformed(name, e.message ?: "invalid permission"))
    }

  val version = frontmatter.version?.let { Semver.parse(it.trim()) }

  return ParseResult.Ok(
    CommandSpec(
      name,
      description,
      agentId,
      body.trim(),
      structure.options,
      structure.trailingArgsName,
      structure.outputFile,
      permissionsSpec.permissions,
      permissionsSpec.externalDirectories,
      structure.temperature,
      structure.parallel,
      version,
    )
  )
}

@Suppress("ReturnCount")
private fun parseStructure(name: String, frontmatter: CommandFrontmatter): StructureResult {
  val optionsResult = parseOptions(name, frontmatter.options)
  if (optionsResult is OptionsParseResult.Err) return StructureResult.Err(optionsResult.error)
  val options = (optionsResult as OptionsParseResult.Ok).options

  val trailingArgsName = frontmatter.trailingArgsName.trimToNull()
  val trailingArgsValidation = validateTrailingArgsName(name, trailingArgsName, options)
  if (trailingArgsValidation is ValidationResult.Err) return StructureResult.Err(trailingArgsValidation.error)

  val outputFile = frontmatter.outputFile.trimToNull()
  val outputFileValidation = validateOutputFile(name, outputFile, options)
  if (outputFileValidation is ValidationResult.Err) return StructureResult.Err(outputFileValidation.error)

  val temperature = frontmatter.temperature
  val temperatureValidation = validateTemperature(name, temperature)
  if (temperatureValidation is ValidationResult.Err) return StructureResult.Err(temperatureValidation.error)

  val parallel = frontmatter.parallel
  val parallelValidation = validateParallel(name, parallel)
  if (parallelValidation is ValidationResult.Err) return StructureResult.Err(parallelValidation.error)

  return StructureResult.Ok(CommandStructure(options, trailingArgsName, outputFile, temperature, parallel))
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

private fun validateTemperature(name: String, temperature: Double?): ValidationResult {
  if (temperature != null && temperature !in 0.0..2.0) {
    return ValidationResult.Err(
      CommandLoadError.Malformed(name, "temperature must be in [0.0, 2.0], got: $temperature")
    )
  }
  return ValidationResult.Ok()
}

private fun validateParallel(name: String, parallel: Int?): ValidationResult {
  if (parallel != null && parallel !in 1..PARALLEL_MAX) {
    return ValidationResult.Err(
      CommandLoadError.Malformed(name, "parallel must be in [1, $PARALLEL_MAX], got: $parallel")
    )
  }
  return ValidationResult.Ok()
}
