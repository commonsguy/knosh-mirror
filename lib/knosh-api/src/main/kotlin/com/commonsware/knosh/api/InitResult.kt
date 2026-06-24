package com.commonsware.knosh.api

import com.commonsware.knosh.agents.ConfigInitException
import com.commonsware.knosh.agents.createGlobalAgentsDir
import com.commonsware.knosh.agents.createGlobalCommandsDir
import com.commonsware.knosh.agents.defaultGlobalConfigFile
import com.commonsware.knosh.agents.defaultLocalConfigFile
import com.commonsware.knosh.agents.installPrepackagedCommands
import com.commonsware.knosh.agents.writeDefaultConfig
import com.commonsware.knosh.common.RuntimeContext
import dev.drewhamilton.poko.Poko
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
    /** Whether the config file was newly written (true) or already existed (false). */
    public val configWritten: Boolean = true,
    /** The list of newly installed pre-packaged command file paths. */
    public val copiedCommands: List<Path> = emptyList(),
  ) : InitResult

  /** The config file could not be written. */
  @Poko public class Failure(public val message: String) : InitResult
}

/**
 * Writes a JSON file containing all Knosh config defaults to the appropriate location.
 *
 * When [global] is `true`, also creates the default agents and commands directories and installs any
 * [prepackagedCommands] that are not already present. If the config file already exists and [global] is `true`, the
 * write is skipped (reported via [InitResult.Success.configWritten]`= false`) but the rest of the operation proceeds.
 * If the config file already exists and [global] is `false`, [InitResult.Failure] is returned immediately.
 *
 * @param global when `true` writes to the global config location and creates the agents and commands directories; when
 *   `false` writes to the local (project-level) config location only
 * @param context the runtime context supplying the [okio.FileSystem] and the home/working directories used for all I/O
 *   and default config locations
 * @param prepackagedCommands a map of filename to content for each bundled command to install; only files that do not
 *   already exist in the commands directory are written
 * @return [InitResult.Success] with the config [Path], optional directory paths, whether the config was newly written,
 *   and the list of newly installed command paths; or [InitResult.Failure] with a human-readable message
 */
public fun initKnoshConfig(
  global: Boolean,
  context: RuntimeContext,
  prepackagedCommands: Map<String, String> = emptyMap(),
): InitResult {
  val fileSystem = context.fileSystem
  val configPath = if (global) defaultGlobalConfigFile(context) else defaultLocalConfigFile(context)

  return try {
    val configWritten =
      if (fileSystem.exists(configPath)) {
        if (!global) return InitResult.Failure("Config file already exists: $configPath")
        false
      } else {
        writeDefaultConfig(global, context)
        true
      }

    val agentsDir = if (global) createGlobalAgentsDir(context) else null
    val commandsDir = if (global) createGlobalCommandsDir(context) else null
    val copied =
      when {
        commandsDir != null -> installPrepackagedCommands(prepackagedCommands, commandsDir, fileSystem)
        else -> emptyList()
      }

    InitResult.Success(configPath, agentsDir, commandsDir, configWritten, copied)
  } catch (e: ConfigInitException) {
    @Suppress("UnsafeCallOnNullableType") InitResult.Failure(e.message!!)
  }
}
