package com.commonsware.knosh.common

import net.mamoe.yamlkt.YamlLiteral
import net.mamoe.yamlkt.YamlMap

/**
 * Parses the `permission:` key from a YAML frontmatter map into a [PermissionsSpec].
 *
 * Tool names absent from [knownToolNames] are silently ignored. When [knownToolNames] is `null`, all tool names are
 * accepted. `external_directory` patterns are expanded via [expandHome] before storage.
 *
 * @param source a human-readable source identifier used in error messages (e.g. `"Agent 'my-agent'"`)
 * @param knownToolNames registered tool names; entries for unknown tools are discarded; `null` accepts all
 * @param yamlMap the decoded YAML frontmatter map to read the `permission:` key from
 * @param userHome the home directory used to expand `~`/`$HOME` in `external_directory` patterns; defaults to the
 *   `user.home` system property
 * @return the parsed [PermissionsSpec]
 * @throws PermissionsParseException if any permission value is invalid (e.g. `"ask"` or unknown string)
 */
public fun parsePermissionsYaml(
  source: String,
  knownToolNames: Set<String>?,
  yamlMap: YamlMap,
  userHome: String = System.getProperty("user.home"),
): PermissionsSpec {
  val permissionElement = yamlMap["permission"] as? YamlMap ?: return PermissionsSpec(emptyMap(), emptyMap())
  val permissions = mutableMapOf<String, List<ToolPermission>>()
  val externalDirectories = mutableMapOf<String, Boolean>()

  for ((keyElement, valueElement) in permissionElement.content) {
    val key = (keyElement as? YamlLiteral)?.content ?: continue

    when {
      key == "external_directory" ->
        externalDirectories.putAll(parseExternalDirectories(source, valueElement, userHome))

      knownToolNames == null || key in knownToolNames ->
        when (valueElement) {
          is YamlLiteral -> {
            val isAllowed = parseIsAllowed(source, key, null, valueElement.content)

            permissions[key] = listOf(ToolPermission("*", isAllowed = isAllowed))
          }

          is YamlMap -> permissions[key] = parsePatternPermissions(source, key, valueElement)

          else -> Unit
        }
    }
  }

  return PermissionsSpec(permissions, externalDirectories)
}

private fun parseExternalDirectories(source: String, valueElement: Any?, userHome: String): Map<String, Boolean> {
  if (valueElement !is YamlMap) {
    throw PermissionsParseException("$source has invalid 'external_directory' permission: expected a map of patterns")
  }

  val result = mutableMapOf<String, Boolean>()

  for ((patternElement, permElement) in valueElement.content) {
    val pattern = (patternElement as? YamlLiteral)?.content ?: continue
    val isAllowed =
      parseIsAllowed(source, "external_directory", pattern, (permElement as? YamlLiteral)?.content.orEmpty())

    result[expandHome(pattern, userHome)] = isAllowed
  }

  return result
}

private fun parsePatternPermissions(source: String, toolName: String, valueElement: YamlMap): List<ToolPermission> {
  val patterns = mutableListOf<ToolPermission>()

  for ((patternElement, permElement) in valueElement.content) {
    val pattern = (patternElement as? YamlLiteral)?.content ?: continue
    val isAllowed = parseIsAllowed(source, toolName, pattern, (permElement as? YamlLiteral)?.content.orEmpty())

    patterns += ToolPermission(pattern, isAllowed = isAllowed)
  }

  return patterns
}

private fun parseIsAllowed(source: String, toolName: String, pattern: String?, value: String): Boolean {
  val context = if (pattern != null) "tool '$toolName' pattern '$pattern'" else "tool '$toolName'"

  return when (value.lowercase()) {
    "allow" -> true
    "deny" -> false
    "ask" ->
      throw PermissionsParseException(
        "$source uses 'ask' for $context: interactive permission prompts are not supported"
      )
    else -> throw PermissionsParseException("$source has invalid permission value '$value' for $context")
  }
}
