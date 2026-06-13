package com.commonsware.knosh.app.subcommands

private val BUNDLED_COMMAND_NAMES = listOf("review-plan.md")

/**
 * Loads all bundled command files from the classpath at `knosh/bundled-commands/<name>`.
 *
 * Returns a map of filename to file content. Filenames whose classpath resource cannot be found are silently omitted.
 *
 * @return a map of bundled filename to UTF-8 file content
 */
internal fun loadBundledCommands(): Map<String, String> =
  BUNDLED_COMMAND_NAMES.mapNotNull { name ->
      val content =
        object {}.javaClass.getResourceAsStream("/knosh/bundled-commands/$name")?.bufferedReader()?.readText()

      content?.let { name to it }
    }
    .toMap()
