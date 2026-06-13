package com.commonsware.knosh.app.subcommands

private const val INDEX_RESOURCE = "/knosh/bundled-commands/_index.txt"
private const val BUNDLED_COMMAND_DIR = "/knosh/bundled-commands"

/**
 * Loads all bundled command files listed in the classpath index resource at `knosh/bundled-commands/_index.txt`.
 *
 * The index is generated at build time by the `processBundledCommands` Gradle task from the contents of
 * `knosh-cli/src/main/resources/knosh/bundled-commands/`. Each non-blank, trimmed line in the index is a filename whose
 * contents are read from `knosh/bundled-commands/<name>` on the classpath.
 *
 * @return a map of bundled filename to UTF-8 file content
 * @throws IllegalStateException if the index resource is absent, or if the index lists a filename whose resource is not
 *   on the classpath. Either condition indicates a packaging defect.
 */
internal fun loadBundledCommands(): Map<String, String> = loadBundledCommands(::classpathResource)

/**
 * Index-based bundled-commands loader with an injectable resolver, for testing.
 *
 * @param load a resolver that maps a classpath resource path (e.g. `/knosh/bundled-commands/foo.md`) to its UTF-8
 *   contents, or `null` if the resource is absent
 * @return a map of bundled filename to UTF-8 file content
 * @throws IllegalStateException if the index is absent or an indexed entry is unresolvable
 */
internal fun loadBundledCommands(load: (String) -> String?): Map<String, String> {
  val indexContent =
    load(INDEX_RESOURCE) ?: error("Bundled commands index resource not found on classpath: $INDEX_RESOURCE")
  val names = indexContent.lineSequence().map(String::trim).filter(String::isNotEmpty).toList()

  return names.associateWith { name ->
    load("$BUNDLED_COMMAND_DIR/$name") ?: error("Bundled command resource missing from classpath: $name")
  }
}

private fun classpathResource(path: String): String? =
  object {}.javaClass.getResourceAsStream(path)?.bufferedReader()?.readText()
