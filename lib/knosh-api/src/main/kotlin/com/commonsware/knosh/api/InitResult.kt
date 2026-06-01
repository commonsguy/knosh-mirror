package com.commonsware.knosh.api

import com.commonsware.knosh.agents.ConfigInitException
import com.commonsware.knosh.agents.createGlobalAgentsDir
import com.commonsware.knosh.agents.createGlobalCommandsDir
import com.commonsware.knosh.agents.writeDefaultConfig
import dev.drewhamilton.poko.Poko
import okio.FileSystem
import okio.Path

/**
 * The result of attempting to initialise a Knosh config file.
 *
 * @see initKnoshConfig
 */
public sealed interface InitResult {
  /** The config file was written successfully. */
  @Poko
  public class Success(
    public val path: Path,
    public val agentsDir: Path? = null,
    public val commandsDir: Path? = null,
  ) : InitResult

  /** The config file could not be written. */
  @Poko public class Failure(public val message: String) : InitResult
}

/**
 * Writes a JSON file containing all Knosh config defaults to the appropriate location.
 *
 * When [global] is `true`, also creates the default agents and commands directories.
 *
 * @param global when `true` writes to the global config location and creates the agents and commands directories; when
 *   `false` writes to the local (project-level) config location only
 * @param fileSystem the [FileSystem] to use for all I/O; defaults to [FileSystem.SYSTEM]
 * @return [InitResult.Success] with the written [Path] and, when [global] is `true`, the agents and commands directory
 *   paths; or [InitResult.Failure] with a human-readable message if any disk operation fails
 */
public fun initKnoshConfig(global: Boolean, fileSystem: FileSystem = FileSystem.SYSTEM): InitResult =
  try {
    val path = writeDefaultConfig(global, fileSystem)
    val agentsDir = if (global) createGlobalAgentsDir(fileSystem) else null
    val commandsDir = if (global) createGlobalCommandsDir(fileSystem) else null
    InitResult.Success(path, agentsDir, commandsDir)
  } catch (e: ConfigInitException) {
    @Suppress("UnsafeCallOnNullableType") InitResult.Failure(e.message!!)
  }
