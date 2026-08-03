package com.commonsware.knosh.agents

import com.commonsware.knosh.common.PermissionsParseException
import com.commonsware.knosh.common.extractFrontmatter
import com.commonsware.knosh.common.parsePermissionsYaml
import net.mamoe.yamlkt.Yaml
import net.mamoe.yamlkt.YamlDecodingException
import net.mamoe.yamlkt.YamlLiteral
import net.mamoe.yamlkt.YamlMap
import okio.FileSystem
import okio.Path

private const val DEFAULT_CONTEXT_LENGTH = 131_072L

/**
 * Loads and parses an agent configuration from the agents directory.
 *
 * The agent file is located at `{agentsDir}/{agentId}.md`. It must contain YAML frontmatter delimited by `---` lines
 * and must include a `model` property.
 *
 * @param agentId the agent identifier; used to derive the filename (`{agentId}.md`)
 * @param knownToolNames the set of tool names registered in the application; permission entries for unknown tool names
 *   are silently ignored
 * @param agentsDir the directory containing agent Markdown files
 * @param fileSystem the [FileSystem] to use; defaults to [FileSystem.SYSTEM]
 * @param userHome the user home directory string used for `~` expansion in external-directory patterns; defaults to the
 *   current `user.home` system property
 * @return the parsed [AgentConfig]
 * @throws AgentConfigException if the file does not exist, has no frontmatter, has missing or invalid properties, or
 *   the agent is disabled
 */
internal fun loadAgentConfig(
  agentId: String,
  knownToolNames: Set<String>,
  agentsDir: Path,
  fileSystem: FileSystem = FileSystem.SYSTEM,
  userHome: String = System.getProperty("user.home"),
): AgentConfig {
  val file = agentsDir / "$agentId.md"

  if (!fileSystem.exists(file)) {
    throw AgentConfigException("Agent configuration file not found: $file")
  }

  return parseContent(agentId, fileSystem.read(file) { readUtf8() }, knownToolNames, userHome)
}

private fun parseContent(agentId: String, content: String, knownToolNames: Set<String>, userHome: String): AgentConfig {
  val (frontmatter, body) =
    extractFrontmatter(content) ?: throw AgentConfigException("Agent '$agentId' configuration file has no frontmatter")

  val yamlMap =
    try {
      Yaml.decodeYamlMapFromString(frontmatter)
    } catch (e: YamlDecodingException) {
      throw AgentConfigException(
        "Agent '$agentId' has malformed frontmatter (hint: values containing ':' must be quoted)",
        cause = e,
      )
    }

  return parseYaml(agentId, yamlMap, body, knownToolNames, userHome)
}

private fun parseYaml(
  agentId: String,
  yamlMap: YamlMap,
  body: String,
  knownToolNames: Set<String>,
  userHome: String,
): AgentConfig {
  val disable = (yamlMap["disable"] as? YamlLiteral)?.content?.toBooleanStrictOrNull() ?: false

  if (disable) {
    throw AgentConfigException("Agent '$agentId' is disabled")
  }

  val (modelProvider, modelName) = parseModel(agentId, yamlMap)
  val contextLength = parseContextLength(agentId, yamlMap)
  val temperature = (yamlMap["temperature"] as? YamlLiteral)?.content?.toDoubleOrNull()
  val description = (yamlMap["description"] as? YamlLiteral)?.content
  val permissionsResult =
    try {
      parsePermissionsYaml("Agent '$agentId'", knownToolNames, yamlMap, userHome)
    } catch (e: PermissionsParseException) {
      throw AgentConfigException(e.message ?: "permission parse error", e)
    }
  val mcpOverrides = parseMcpOverrides(agentId, yamlMap)

  return AgentConfig(
    modelProvider = modelProvider,
    modelName = modelName,
    contextLength = contextLength,
    temperature = temperature,
    disable = disable,
    permissions = permissionsResult.permissions,
    externalDirectories = permissionsResult.externalDirectories,
    systemPrompt = body,
    description = description,
    mcpOverrides = mcpOverrides,
  )
}

private fun parseMcpOverrides(agentId: String, yamlMap: YamlMap): Map<String, Boolean> {
  val mcpElement = yamlMap["mcp"] as? YamlMap ?: return emptyMap()
  val overrides = linkedMapOf<String, Boolean>()

  for ((keyElement, valueElement) in mcpElement.content) {
    val key = (keyElement as? YamlLiteral)?.content ?: continue
    val rawValue = (valueElement as? YamlLiteral)?.content

    overrides[key] =
      rawValue?.toBooleanStrictOrNull()
        ?: throw AgentConfigException(
          "Agent '$agentId' has invalid 'mcp' value '$rawValue' for '$key': expected true or false"
        )
  }

  return overrides
}

private fun parseModel(agentId: String, yamlMap: YamlMap): Pair<String, String> {
  val rawModel =
    (yamlMap["model"] as? YamlLiteral)?.content
      ?: throw AgentConfigException("Agent '$agentId' is missing required 'model' property")

  val slashIndex = rawModel.indexOf('/')

  if (slashIndex == -1) {
    throw AgentConfigException(
      "Agent '$agentId' has invalid 'model' value '$rawModel': expected 'provider/name' format"
    )
  }

  return Pair(rawModel.substring(0, slashIndex), rawModel.substring(slashIndex + 1))
}

private fun parseContextLength(agentId: String, yamlMap: YamlMap): Long {
  val raw = (yamlMap["contextLength"] as? YamlLiteral)?.content ?: return DEFAULT_CONTEXT_LENGTH

  return raw.toLongOrNull()
    ?: throw AgentConfigException("Agent '$agentId' has invalid 'contextLength' value '$raw': expected an integer")
}
