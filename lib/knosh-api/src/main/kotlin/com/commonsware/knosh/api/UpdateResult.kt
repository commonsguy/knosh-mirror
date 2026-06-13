package com.commonsware.knosh.api

import com.commonsware.knosh.commands.CommandUpdateException
import com.commonsware.knosh.commands.CommandUpdateOutcome
import com.commonsware.knosh.commands.updatePrepackagedCommands as updateInLib
import dev.drewhamilton.poko.Poko
import okio.FileSystem
import okio.IOException
import okio.Path

/**
 * The result of attempting to run a bundled command update.
 *
 * @see updatePrepackagedCommands
 */
public sealed interface UpdateResult {
  /** The update completed and per-command outcomes are available. */
  @Poko
  public class Success(
    /** The resolved commands directory. */
    public val commandsDir: Path,
    /** The per-command outcomes, in the order the bundled entries were supplied. */
    public val outcomes: List<CommandUpdateOutcome>,
  ) : UpdateResult

  /** The update could not complete (typically because of an I/O error). */
  @Poko public class Failure(public val message: String) : UpdateResult
}

/**
 * Runs the bundled-command update against [commandsDir], creating the directory if needed.
 *
 * @param commandsDir the resolved commands directory
 * @param bundled a map of filename → bundled file content; iteration order is preserved
 * @param installNew when `true`, missing files are installed; when `false`, missing files are skipped
 * @param dryRun when `true`, no writes are performed but the outcomes reflect what would have happened
 * @param fileSystem the [FileSystem] to use; defaults to [FileSystem.SYSTEM]
 * @return [UpdateResult.Success] with the per-command outcomes, or [UpdateResult.Failure] with a message
 */
public fun updatePrepackagedCommands(
  commandsDir: Path,
  bundled: Map<String, String>,
  installNew: Boolean,
  dryRun: Boolean,
  fileSystem: FileSystem = FileSystem.SYSTEM,
): UpdateResult =
  try {
    if (!fileSystem.exists(commandsDir) && !dryRun) {
      fileSystem.createDirectories(commandsDir)
    }

    val outcomes = updateInLib(commandsDir, bundled, installNew, dryRun, fileSystem)

    UpdateResult.Success(commandsDir, outcomes)
  } catch (e: CommandUpdateException) {
    @Suppress("UnsafeCallOnNullableType") UpdateResult.Failure(e.message!!)
  } catch (e: IOException) {
    UpdateResult.Failure(e.message ?: "I/O error: ${e::class.simpleName}")
  }
