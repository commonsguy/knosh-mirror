package com.commonsware.knosh.commands

import dev.drewhamilton.poko.Poko

/**
 * A single option defined in a file-defined command's YAML frontmatter.
 *
 * @property name the option name without the `--` prefix (e.g. `"format"` maps to `--format` on the CLI)
 * @property help optional help text shown in `--help` output; `null` when absent
 * @property type the type of value this option accepts
 * @property required when `true` the CLI fails if the option is not supplied; ignored for [OptionType.BooleanFlagType]
 * @property multiple when `true` the option may be supplied multiple times and values are collected as a list; ignored
 *   for [OptionType.BooleanFlagType]
 */
@Poko
public class CommandOptionSpec(
  public val name: String,
  public val help: String?,
  public val type: OptionType,
  public val required: Boolean,
  public val multiple: Boolean,
)

/** The value type for a [CommandOptionSpec]. */
public sealed interface OptionType {

  /** Accepts any string value. */
  public data object StringType : OptionType

  /** Accepts an integer value. */
  public data object IntType : OptionType

  /** Accepts a floating-point value. */
  public data object FloatType : OptionType

  /**
   * A boolean flag: presence on the command line means `true`; absence means `false`.
   *
   * The [CommandOptionSpec.required] and [CommandOptionSpec.multiple] fields are ignored for this type.
   */
  public data object BooleanFlagType : OptionType

  /**
   * Restricts the accepted value to one of [choices].
   *
   * @property choices the non-empty list of accepted string values
   */
  @Poko public class ChoiceType(public val choices: List<String>) : OptionType

  /**
   * Accepts a filesystem path string.
   *
   * The parent directory of the supplied path must exist when the command is invoked, but the file itself need not.
   */
  public data object FileType : OptionType
}
