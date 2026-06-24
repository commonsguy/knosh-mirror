@file:Suppress("MatchingDeclarationName")

package com.commonsware.knosh.agents

import com.commonsware.knosh.common.ToolPermission
import com.commonsware.knosh.common.extractFrontmatter
import dev.drewhamilton.poko.Poko
import net.mamoe.yamlkt.Yaml
import net.mamoe.yamlkt.YamlDecodingException
import net.mamoe.yamlkt.YamlLiteral
import net.mamoe.yamlkt.YamlMap
import okio.FileSystem
import okio.Path

/**
 * The result of parsing a single agent file during a directory listing.
 *
 * Files that are disabled, have no frontmatter, or are missing the required `model` field are silently skipped (null
 * from internal parsing). Files whose YAML cannot be decoded are represented as [ParseError].
 */
public sealed interface AgentEntryResult {
  /**
   * A successfully parsed, enabled agent with a valid model.
   *
   * @property entry the parsed [AgentEntry]
   */
  public class Valid(public val entry: AgentEntry) : AgentEntryResult

  /**
   * An agent file whose YAML frontmatter could not be decoded.
   *
   * @property name the agent identifier derived from the filename (without `.md`)
   * @property message a human-readable description of the parse failure
   */
  public class ParseError(public val name: String, public val message: String) : AgentEntryResult
}

/**
 * Scans [agentsDir] for `*.md` files and returns an [AgentEntryResult] for each file that is either valid or has a YAML
 * parse error.
 *
 * Files are returned sorted by name. Files that are disabled, missing a `model` key, or have no frontmatter are
 * silently skipped. Files with unparseable YAML are returned as [AgentEntryResult.ParseError].
 *
 * @param agentsDir the directory to scan; if it does not exist an empty list is returned
 * @param fileSystem the [FileSystem] to use; defaults to [FileSystem.SYSTEM]
 * @return a list of [AgentEntryResult] values sorted by filename
 */
internal fun listAgentEntries(agentsDir: Path, fileSystem: FileSystem = FileSystem.SYSTEM): List<AgentEntryResult> {
  if (!fileSystem.exists(agentsDir)) return emptyList()

  return fileSystem
    .list(agentsDir)
    .filter { it.name.endsWith(".md") }
    .sortedBy { it.name }
    .mapNotNull { file -> runCatching { parseAgentEntry(file, fileSystem) }.getOrNull() }
}

private fun parseAgentEntry(file: Path, fileSystem: FileSystem): AgentEntryResult? {
  val frontmatterText = extractFrontmatter(fileSystem.read(file) { readUtf8() })?.first ?: return null
  val name = file.name.removeSuffix(".md")

  val result: AgentEntryResult? =
    try {
      val yamlMap = Yaml.decodeYamlMapFromString(frontmatterText)
      buildAgentEntry(file, yamlMap)?.let { AgentEntryResult.Valid(it) }
    } catch (_: YamlDecodingException) {
      AgentEntryResult.ParseError(
        name = name,
        message = "Failed to parse YAML frontmatter (hint: values containing ':' must be quoted)",
      )
    }

  return result
}

private fun buildAgentEntry(file: Path, yamlMap: YamlMap): AgentEntry? {
  val disabled = (yamlMap["disable"] as? YamlLiteral)?.content?.toBooleanStrictOrNull() ?: false
  val model = (yamlMap["model"] as? YamlLiteral)?.content

  return when {
    disabled -> null
    model == null -> null
    else -> {
      val description = (yamlMap["description"] as? YamlLiteral)?.content
      val name = file.name.removeSuffix(".md")
      AgentEntry(name = name, description = description, model = model)
    }
  }
}

/**
 * A lightweight summary of an agent definition, derived from its Markdown frontmatter.
 *
 * @property name the agent identifier, derived from the filename without the `.md` extension
 * @property description an optional human-readable description from the `description` frontmatter key
 * @property model the full model identifier in `provider/name` format (e.g. `anthropic/claude-sonnet-4-5`)
 */
@Poko public class AgentEntry(public val name: String, public val description: String?, public val model: String)

/**
 * The permissions extracted from one agent configuration file.
 *
 * @property agentName the agent identifier (filename without `.md`)
 * @property toolPermissions per-tool permission rules, keyed by tool name; only tools present in the agent config's
 *   `permission` block appear as keys
 */
@Poko
public class AgentPermissionsEntry(
  public val agentName: String,
  public val toolPermissions: Map<String, List<ToolPermission>>,
)

/**
 * Scans [agentsDir] for `*.md` files and returns an [AgentPermissionsEntry] for each valid, enabled agent.
 *
 * Files that are disabled, missing a `model` key, have no frontmatter, or have unparseable YAML are silently skipped.
 * Results are sorted by agent name.
 *
 * @param agentsDir the directory to scan; if it does not exist an empty list is returned
 * @param knownToolNames the set of tool names registered in the application; permission entries for unknown tool names
 *   are silently ignored (delegated to [loadAgentConfig])
 * @param fileSystem the [FileSystem] to use; defaults to [FileSystem.SYSTEM]
 * @param userHome the user home directory string used for `~` expansion in external-directory patterns; defaults to
 *   the current `user.home` system property
 * @return a list of [AgentPermissionsEntry] values sorted by agent name
 */
internal fun listAgentPermissionsEntries(
  agentsDir: Path,
  knownToolNames: Set<String>,
  fileSystem: FileSystem = FileSystem.SYSTEM,
  userHome: String = System.getProperty("user.home"),
): List<AgentPermissionsEntry> =
  listAgentEntries(agentsDir, fileSystem).filterIsInstance<AgentEntryResult.Valid>().mapNotNull { result ->
    runCatching { loadAgentConfig(result.entry.name, knownToolNames, agentsDir, fileSystem, userHome) }
      .getOrNull()
      ?.let { config -> AgentPermissionsEntry(result.entry.name, config.permissions) }
  }
