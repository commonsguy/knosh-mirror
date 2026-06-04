package com.commonsware.knosh.commands

import dev.drewhamilton.poko.Poko

/**
 * A user-defined Knosh subcommand loaded from a Markdown file.
 *
 * @property name the command name (filename minus `.md`)
 * @property description the help text from the `description` frontmatter key, or `null` if absent
 * @property agentId the agent ID to run the prompt against, from the `agent` frontmatter key
 * @property promptBody the Markdown body that is sent verbatim as the prompt
 * @property options the CLI options declared in the `options` frontmatter key; empty when absent
 */
@Poko
public class CommandSpec(
  public val name: String,
  public val description: String?,
  public val agentId: String,
  public val promptBody: String,
  public val options: List<CommandOptionSpec> = emptyList(),
)
