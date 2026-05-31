package com.commonsware.knosh.agents

import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.createParentDirectories
import kotlin.io.path.exists
import kotlin.io.path.writeText
import kotlinx.serialization.json.Json

private val prettyJson = Json {
  prettyPrint = true
  encodeDefaults = true
}

/**
 * Writes a JSON file containing all [KnoshConfig] defaults to the appropriate location.
 *
 * @param global when `true` writes to [defaultGlobalConfigFile]; when `false` writes to [defaultLocalConfigFile]
 * @param configFile overrides the resolved path; used in tests only
 * @return the [Path] that was written
 * @throws ConfigInitException if the file already exists or a disk I/O error occurs
 */
public fun writeDefaultConfig(global: Boolean, configFile: Path? = null): Path {
  val target = configFile ?: if (global) defaultGlobalConfigFile else defaultLocalConfigFile

  if (target.exists()) {
    throw ConfigInitException("Config file already exists: $target")
  }

  return try {
    target.createParentDirectories()
    target.writeText(prettyJson.encodeToString(KnoshConfig()))
    target
  } catch (e: IOException) {
    throw ConfigInitException("Failed to write config file '$target': ${e.message}", e)
  }
}

/**
 * The default agents directory for the global configuration: `~/.config/knosh/agents/`.
 *
 * @see createGlobalAgentsDir
 */
public val defaultGlobalAgentsDir: Path = Path.of(System.getProperty("user.home"), ".config", "knosh", "agents")

/**
 * Creates the global agents directory, creating any missing parent directories.
 *
 * This operation is idempotent: if the directory already exists the function succeeds silently.
 *
 * @param agentsDirOverride overrides the resolved path; used in tests only
 * @return the [Path] of the created (or already-existing) directory
 * @throws ConfigInitException if a disk I/O error prevents directory creation
 */
public fun createGlobalAgentsDir(agentsDirOverride: Path? = null): Path {
  val target = agentsDirOverride ?: defaultGlobalAgentsDir

  return try {
    Files.createDirectories(target)
    target
  } catch (e: IOException) {
    throw ConfigInitException("Failed to create agents directory '$target': ${e.message}", e)
  }
}

/**
 * The default commands directory for the global configuration: `~/.config/knosh/commands/`.
 *
 * @see createGlobalCommandsDir
 */
public val defaultGlobalCommandsDir: Path = Path.of(System.getProperty("user.home"), ".config", "knosh", "commands")

/**
 * Creates the global commands directory, creating any missing parent directories.
 *
 * This operation is idempotent: if the directory already exists the function succeeds silently.
 *
 * @param override overrides the resolved path; used in tests only
 * @return the [Path] of the created (or already-existing) directory
 * @throws ConfigInitException if a disk I/O error prevents directory creation
 */
public fun createGlobalCommandsDir(override: Path? = null): Path {
  val target = override ?: defaultGlobalCommandsDir

  return try {
    Files.createDirectories(target)
    target
  } catch (e: IOException) {
    throw ConfigInitException("Failed to create commands directory '$target': ${e.message}", e)
  }
}
