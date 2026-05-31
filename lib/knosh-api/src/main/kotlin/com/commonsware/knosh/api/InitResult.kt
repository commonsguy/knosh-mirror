package com.commonsware.knosh.api

import com.commonsware.knosh.agents.ConfigInitException
import com.commonsware.knosh.agents.createGlobalAgentsDir
import com.commonsware.knosh.agents.createGlobalCommandsDir
import com.commonsware.knosh.agents.writeDefaultConfig
import dev.drewhamilton.poko.Poko
import java.nio.file.Path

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
 * @param configFile overrides the resolved config path; used in tests only
 * @param agentsDirOverride overrides the resolved agents directory path; used in tests only
 * @param commandsDirOverride overrides the resolved commands directory path; used in tests only
 * @return [InitResult.Success] with the written [Path] and, when [global] is `true`, the agents and commands directory
 *   paths; or [InitResult.Failure] with a human-readable message if any disk operation fails
 */
public fun initKnoshConfig(
  global: Boolean,
  configFile: Path? = null,
  agentsDirOverride: Path? = null,
  commandsDirOverride: Path? = null,
): InitResult =
  try {
    val path = writeDefaultConfig(global, configFile)
    val agentsDir = if (global) createGlobalAgentsDir(agentsDirOverride) else null
    val commandsDir = if (global) createGlobalCommandsDir(commandsDirOverride) else null
    InitResult.Success(path, agentsDir, commandsDir)
  } catch (e: ConfigInitException) {
    @Suppress("UnsafeCallOnNullableType") InitResult.Failure(e.message!!)
  }
