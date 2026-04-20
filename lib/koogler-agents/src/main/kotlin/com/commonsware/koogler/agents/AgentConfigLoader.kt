package com.commonsware.koogler.agents

import java.nio.file.Path
import kotlin.io.path.exists
import kotlin.io.path.readText
import net.mamoe.yamlkt.Yaml
import net.mamoe.yamlkt.YamlDecodingException
import net.mamoe.yamlkt.YamlLiteral
import net.mamoe.yamlkt.YamlMap

// Offsets within the frontmatter delimiters ("---" / "\n---").
private const val FRONTMATTER_SEARCH_START = 3 // skip past opening "---"
private const val FRONTMATTER_CONTENT_START = 4 // skip "---\n"
private const val FRONTMATTER_END_LENGTH = 4 // length of "\n---"

private const val DEFAULT_CONTEXT_LENGTH = 131_072L

private fun defaultAgentsDir(): Path = Path.of(System.getProperty("user.home"), ".config", "opencode", "agents")

/**
 * Loads and parses an agent configuration from the OpenCode agents directory.
 *
 * The agent file is located at `{agentsDir}/{agentId}.md`. It must contain YAML frontmatter delimited by `---` lines
 * and must include a `model` property.
 *
 * @param agentId the agent identifier; used to derive the filename (`{agentId}.md`)
 * @param knownToolNames the set of tool names registered in the application; permission entries for unknown tool names
 *   are silently ignored
 * @param agentsDir the directory containing agent Markdown files; defaults to `~/.config/opencode/agents/`
 * @return the parsed [AgentConfig]
 * @throws AgentConfigException if the file does not exist, has no frontmatter, has missing or invalid properties, or
 *   the agent is disabled
 */
internal fun loadAgentConfig(
  agentId: String,
  knownToolNames: Set<String>,
  agentsDir: Path = defaultAgentsDir(),
): AgentConfig {
  val file = agentsDir.resolve("$agentId.md")

  if (!file.exists()) {
    throw AgentConfigException("Agent configuration file not found: $file")
  }

  return parseContent(agentId, file.readText(), knownToolNames)
}

private fun parseContent(agentId: String, content: String, knownToolNames: Set<String>): AgentConfig {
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

  return parseYaml(agentId, yamlMap, body, knownToolNames)
}

private fun parseYaml(agentId: String, yamlMap: YamlMap, body: String, knownToolNames: Set<String>): AgentConfig {
  val disable = (yamlMap["disable"] as? YamlLiteral)?.content?.toBooleanStrictOrNull() ?: false

  if (disable) {
    throw AgentConfigException("Agent '$agentId' is disabled")
  }

  val (modelProvider, modelName) = parseModel(agentId, yamlMap)
  val contextLength = parseContextLength(agentId, yamlMap)
  val temperature = (yamlMap["temperature"] as? YamlLiteral)?.content?.toDoubleOrNull()
  val steps = (yamlMap["steps"] as? YamlLiteral)?.content?.toIntOrNull()
  val description = (yamlMap["description"] as? YamlLiteral)?.content
  val permissionsResult = parsePermissions(agentId, knownToolNames, yamlMap)

  return AgentConfig(
    modelProvider = modelProvider,
    modelName = modelName,
    contextLength = contextLength,
    temperature = temperature,
    steps = steps,
    disable = disable,
    permissions = permissionsResult.permissions,
    externalDirectories = permissionsResult.externalDirectories,
    systemPrompt = body,
    description = description,
  )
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

/** Returns the frontmatter YAML and body pair, or null if no frontmatter is present. */
internal fun extractFrontmatter(content: String): Pair<String, String>? {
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

private data class PermissionsResult(
  val permissions: Map<String, List<ToolPermission>>,
  val externalDirectories: Map<String, Boolean>,
)

private fun parsePermissions(agentId: String, knownToolNames: Set<String>, yamlMap: YamlMap): PermissionsResult {
  val permissionElement = yamlMap["permission"] as? YamlMap ?: return PermissionsResult(emptyMap(), emptyMap())
  val permissions = mutableMapOf<String, List<ToolPermission>>()
  val externalDirectories = mutableMapOf<String, Boolean>()

  for ((keyElement, valueElement) in permissionElement.content) {
    val key = (keyElement as? YamlLiteral)?.content ?: continue

    when (key) {
      "external_directory" -> {
        if (valueElement !is YamlMap) {
          throw AgentConfigException(
            "Agent '$agentId' has invalid 'external_directory' permission: expected a map of patterns"
          )
        }

        for ((patternElement, permElement) in valueElement.content) {
          val pattern = (patternElement as? YamlLiteral)?.content ?: continue
          val isAllowed =
            parseIsAllowed(agentId, "external_directory", pattern, (permElement as? YamlLiteral)?.content.orEmpty())

          externalDirectories[expandHome(pattern)] = isAllowed
        }
      }

      in knownToolNames ->
        when (valueElement) {
          is YamlLiteral -> {
            val isAllowed = parseIsAllowed(agentId, key, null, valueElement.content)

            permissions[key] = listOf(ToolPermission("*", isAllowed = isAllowed))
          }

          is YamlMap -> {
            permissions[key] = parsePatternPermissions(agentId, key, valueElement)
          }

          else -> Unit
        }
    }
  }

  return PermissionsResult(permissions, externalDirectories)
}

private fun parsePatternPermissions(agentId: String, toolName: String, valueElement: YamlMap): List<ToolPermission> {
  val patterns = mutableListOf<ToolPermission>()

  for ((patternElement, permElement) in valueElement.content) {
    val pattern = (patternElement as? YamlLiteral)?.content ?: continue
    val isAllowed = parseIsAllowed(agentId, toolName, pattern, (permElement as? YamlLiteral)?.content.orEmpty())

    patterns += ToolPermission(pattern, isAllowed = isAllowed)
  }

  return patterns
}

/**
 * Parses a permission string value into a Boolean.
 *
 * @param agentId the agent identifier, used in error messages
 * @param toolName the tool name, used in error messages
 * @param pattern the pattern context if parsing a pattern-level permission, or null for simple permissions; used in
 *   error messages
 * @param value the raw permission string from the YAML
 * @return `true` for `allow`, `false` for `deny`
 * @throws AgentConfigException if the value is `ask` (not supported) or unrecognised
 */
private fun parseIsAllowed(agentId: String, toolName: String, pattern: String?, value: String): Boolean {
  val context = if (pattern != null) "tool '$toolName' pattern '$pattern'" else "tool '$toolName'"

  return when (value.lowercase()) {
    "allow" -> true
    "deny" -> false
    "ask" ->
      throw AgentConfigException(
        "Agent '$agentId' uses 'ask' for $context: interactive permission prompts are not supported"
      )
    else -> throw AgentConfigException("Agent '$agentId' has invalid permission value '$value' for $context")
  }
}
