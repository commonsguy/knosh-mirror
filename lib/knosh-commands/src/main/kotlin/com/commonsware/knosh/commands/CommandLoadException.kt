package com.commonsware.knosh.commands

/**
 * Thrown when one or more command files fail to load.
 *
 * @property errors the individual load errors; never empty
 */
public class CommandLoadException(public val errors: List<CommandLoadError>) :
  RuntimeException(errors.joinToString("\n") { it.message })
