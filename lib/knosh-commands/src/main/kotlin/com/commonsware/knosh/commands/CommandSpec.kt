package com.commonsware.knosh.commands

import com.commonsware.knosh.common.ToolPermission
import dev.drewhamilton.poko.Poko

/**
 * A user-defined Knosh subcommand loaded from a Markdown file.
 *
 * @property name the command name (filename minus `.md`)
 * @property description the help text from the `description` frontmatter key, or `null` if absent
 * @property agentId the agent ID to run the prompt against, from the `agent` frontmatter key, or `null` when the key is
 *   absent (in which case the user must supply `--agentId` at invocation)
 * @property promptBody the Markdown body that is sent verbatim as the prompt
 * @property options the CLI options declared in the `options` frontmatter key; empty when absent
 * @property trailingArgsName the name used as the Mustache context key for trailing positional arguments, or `null` to
 *   default to `__extra`
 * @property outputFile the output file path (option name or Mustache template), or `null` to print responses to stdout
 * @property permissions per-tool permission rules from the `permission:` frontmatter key; empty when absent
 * @property externalDirectories external directory access rules from the `permission:` frontmatter key; empty when
 *   absent
 * @property temperature optional LLM sampling temperature from the `temperature:` frontmatter key, in `[0.0, 2.0]`;
 *   `null` defers to the agent configuration
 * @property parallel optional maximum number of concurrent Cartesian-product iterations from the `parallel:`
 *   frontmatter key, in `[1, 32]`; `null` defaults to sequential execution
 * @property version the parsed semver version from the `version:` frontmatter key, or `null` when absent or
 *   unparseable; used by `knosh update` to decide whether a bundled copy supersedes the on-disk copy
 */
@Poko
public class CommandSpec(
  public val name: String,
  public val description: String?,
  public val agentId: String?,
  public val promptBody: String,
  public val options: List<CommandOptionSpec> = emptyList(),
  public val trailingArgsName: String? = null,
  public val outputFile: String? = null,
  public val permissions: Map<String, List<ToolPermission>> = emptyMap(),
  public val externalDirectories: Map<String, Boolean> = emptyMap(),
  public val temperature: Double? = null,
  public val parallel: Int? = null,
  public val version: Semver? = null,
)
