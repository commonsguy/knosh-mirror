package com.commonsware.knosh.commands

import kotlinx.serialization.Serializable

/**
 * YAML-deserialized representation of a command file's frontmatter block.
 *
 * Converted to [CommandSpec] by [loadCommandSpecs]. The [agent] field is nullable; an absent or blank value results in
 * `CommandSpec.agentId == null`, which makes `--agentId` required at invocation.
 *
 * @property agent the agent ID from the `agent` key, or `null` when the key is absent
 * @property description optional human-readable description from the `description` key
 * @property options the list of option entries; empty when the `options` key is absent
 * @property trailingArgsName optional name used as the Mustache context key for trailing positional arguments
 * @property outputFile optional path (option name or Mustache template) for each iteration's LLM output
 * @property temperature optional LLM sampling temperature in `[0.0, 2.0]`; validated at load time
 * @property parallel optional maximum number of concurrent iterations in `[1, 32]`; validated at load time
 * @property version optional semver string for this command's version; lax-parsed at load time (invalid -> `null`)
 */
@Serializable
internal data class CommandFrontmatter(
  val agent: String? = null,
  val description: String? = null,
  val options: List<OptionEntryDto> = emptyList(),
  val trailingArgsName: String? = null,
  val outputFile: String? = null,
  val temperature: Double? = null,
  val parallel: Int? = null,
  val version: String? = null,
)

/**
 * YAML-deserialized representation of a single entry in the frontmatter `options` sequence.
 *
 * @property name the option name without the `--` prefix
 * @property help optional help text shown in `--help` output
 * @property type the type string: `"string"`, `"int"`, `"float"`, `"boolean"`, `"choice"`, or `"file"`
 * @property required whether the option is required on the command line; defaults to `false`
 * @property multiple whether the option may be supplied multiple times; defaults to `false`
 * @property choices the accepted values when [type] is `"choice"`; `null` or absent otherwise
 */
@Serializable
internal data class OptionEntryDto(
  val name: String,
  val help: String? = null,
  val type: String,
  val required: Boolean = false,
  val multiple: Boolean = false,
  val choices: List<String>? = null,
)
