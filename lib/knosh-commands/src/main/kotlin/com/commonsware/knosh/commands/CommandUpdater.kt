package com.commonsware.knosh.commands

import com.commonsware.knosh.common.extractFrontmatter
import dev.drewhamilton.poko.Poko
import net.mamoe.yamlkt.Yaml
import net.mamoe.yamlkt.YamlDecodingException
import okio.FileSystem
import okio.IOException
import okio.Path

/** Per-command outcome of [updatePrepackagedCommands]. See each subtype's KDoc for the meaning. */
public sealed interface CommandUpdateOutcome {
  /** The bundled command's filename (e.g. `review-plan.md`). */
  public val filename: String

  /** A human-readable message describing the outcome. */
  public val message: String

  /** The bundled file was new on disk and was written. */
  @Poko
  public class Installed(
    override val filename: String,
    public val version: Semver,
    /** When `true`, the write was skipped because the caller passed `dryRun = true`. */
    public val dryRun: Boolean,
  ) : CommandUpdateOutcome {
    override val message: String
      get() = if (dryRun) "[dry-run] Would install: $filename ($version)" else "Installed: $filename ($version)"
  }

  /** The bundled file was new on disk, but `installNew = false` so nothing was written. */
  @Poko
  public class SkippedNotInstalled(override val filename: String, public val version: Semver) : CommandUpdateOutcome {
    override val message: String
      get() = "Skipped: $filename (--no-install)"
  }

  /** The on-disk file existed and had no parseable version, so it is assumed to be user-modified. */
  @Poko
  public class SkippedUserModified(override val filename: String) : CommandUpdateOutcome {
    override val message: String
      get() = "Skipped: $filename (user-modified)"
  }

  /** The bundled version was newer than the on-disk version and the on-disk file was overwritten. */
  @Poko
  public class Updated(
    override val filename: String,
    public val from: Semver,
    public val to: Semver,
    /** When `true`, the write was skipped because the caller passed `dryRun = true`. */
    public val dryRun: Boolean,
  ) : CommandUpdateOutcome {
    override val message: String
      get() = if (dryRun) "[dry-run] Would update: $filename ($from → $to)" else "Updated: $filename ($from → $to)"
  }

  /** The bundled version was equal to or older than the on-disk version. */
  @Poko
  public class SkippedAlreadyCurrent(override val filename: String, public val version: Semver) : CommandUpdateOutcome {
    override val message: String
      get() = "Skipped: $filename (already $version)"
  }

  /** The bundled file's frontmatter has no parseable version, so it is ignored. */
  @Poko
  public class SkippedBundledHasNoVersion(override val filename: String) : CommandUpdateOutcome {
    override val message: String
      get() = "Skipped: $filename (bundled has no version)"
  }
}

/**
 * Thrown when a bundled file cannot be written to disk during [updatePrepackagedCommands].
 *
 * @param message a human-readable description of the failure
 * @param cause the underlying I/O exception
 */
public class CommandUpdateException(message: String, cause: Throwable) : RuntimeException(message, cause)

/**
 * Compares each entry in [bundled] against its on-disk counterpart in [commandsDir] and applies the update rules.
 *
 * Decision matrix:
 * 1. Bundled `version` missing or unparseable → [CommandUpdateOutcome.SkippedBundledHasNoVersion].
 * 2. Target file absent and [installNew] → write (unless [dryRun]) → [CommandUpdateOutcome.Installed].
 * 3. Target file absent and not [installNew] → [CommandUpdateOutcome.SkippedNotInstalled].
 * 4. Target file present, on-disk version missing or unparseable → [CommandUpdateOutcome.SkippedUserModified].
 * 5. Target file present, bundled > on-disk → write (unless [dryRun]) → [CommandUpdateOutcome.Updated].
 * 6. Target file present, bundled ≤ on-disk → [CommandUpdateOutcome.SkippedAlreadyCurrent].
 *
 * @param commandsDir the directory containing the on-disk commands; created if absent when a write would happen
 * @param bundled a map of filename to bundled file content; iteration order is preserved in the result
 * @param installNew when `true`, missing files are installed; when `false`, missing files are skipped
 * @param dryRun when `true`, no writes are performed but the result reflects what would have happened
 * @param fileSystem the [FileSystem] to use; defaults to [FileSystem.SYSTEM]
 * @return one [CommandUpdateOutcome] per input entry, in input order
 * @throws CommandUpdateException when a write fails
 */
public fun updatePrepackagedCommands(
  commandsDir: Path,
  bundled: Map<String, String>,
  installNew: Boolean,
  dryRun: Boolean,
  fileSystem: FileSystem = FileSystem.SYSTEM,
): List<CommandUpdateOutcome> {
  val outcomes = mutableListOf<CommandUpdateOutcome>()

  for ((filename, content) in bundled) {
    outcomes += decideOne(commandsDir, filename, content, installNew, dryRun, fileSystem)
  }

  return outcomes
}

@Suppress("ReturnCount")
private fun decideOne(
  commandsDir: Path,
  filename: String,
  bundledContent: String,
  installNew: Boolean,
  dryRun: Boolean,
  fileSystem: FileSystem,
): CommandUpdateOutcome {
  val bundledVersion =
    extractVersion(bundledContent) ?: return CommandUpdateOutcome.SkippedBundledHasNoVersion(filename)
  val target = commandsDir / filename

  if (!fileSystem.exists(target)) {
    if (!installNew) return CommandUpdateOutcome.SkippedNotInstalled(filename, bundledVersion)

    writeIfNotDryRun(target, bundledContent, fileSystem, dryRun)

    return CommandUpdateOutcome.Installed(filename, bundledVersion, dryRun)
  }

  val onDiskContent = readOrThrow(target, fileSystem)
  val onDiskVersion = extractVersion(onDiskContent) ?: return CommandUpdateOutcome.SkippedUserModified(filename)

  if (bundledVersion > onDiskVersion) {
    writeIfNotDryRun(target, bundledContent, fileSystem, dryRun)

    return CommandUpdateOutcome.Updated(filename, onDiskVersion, bundledVersion, dryRun)
  }

  return CommandUpdateOutcome.SkippedAlreadyCurrent(filename, onDiskVersion)
}

private fun writeIfNotDryRun(target: Path, content: String, fileSystem: FileSystem, dryRun: Boolean) {
  if (dryRun) return

  target.parent?.let { fileSystem.createDirectories(it) }

  try {
    fileSystem.write(target) { writeUtf8(content) }
  } catch (e: IOException) {
    throw CommandUpdateException("Failed to write '$target': ${e.message}", e)
  }
}

private fun readOrThrow(target: Path, fileSystem: FileSystem): String =
  try {
    fileSystem.read(target) { readUtf8() }
  } catch (e: IOException) {
    throw CommandUpdateException("Failed to read '$target': ${e.message}", e)
  }

/**
 * Extracts the `version:` field from the YAML frontmatter of [content] and parses it as strict semver.
 *
 * Returns `null` when:
 * - the content has no YAML frontmatter
 * - the YAML cannot be decoded
 * - the `version` field is absent
 * - the field value is not a strict semver string
 */
@Suppress("SwallowedException")
private fun extractVersion(content: String): Semver? {
  val frontText = extractFrontmatter(content)?.first ?: return null

  val frontmatter: CommandFrontmatter? =
    try {
      Yaml.decodeFromString(CommandFrontmatter.serializer(), frontText)
    } catch (e: YamlDecodingException) {
      null
    }

  return frontmatter?.version?.let { Semver.parse(it.trim()) }
}
