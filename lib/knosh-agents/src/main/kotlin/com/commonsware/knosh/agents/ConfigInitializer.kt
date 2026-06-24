package com.commonsware.knosh.agents

import com.commonsware.knosh.common.RuntimeContext
import kotlinx.serialization.json.Json
import okio.FileSystem
import okio.IOException as OkioIOException
import okio.Path

private val prettyJson = Json {
  prettyPrint = true
  encodeDefaults = true
}

/**
 * The default agents directory for the global configuration: `~/.config/knosh/agents/`.
 *
 * @param context the runtime context whose [RuntimeContext.userHome] anchors the path
 * @return the default global agents directory path
 * @see createGlobalAgentsDir
 */
public fun defaultGlobalAgentsDir(context: RuntimeContext): Path = context.userHome / ".config" / "knosh" / "agents"

/**
 * The default commands directory for the global configuration: `~/.config/knosh/commands/`.
 *
 * @param context the runtime context whose [RuntimeContext.userHome] anchors the path
 * @return the default global commands directory path
 * @see createGlobalCommandsDir
 */
public fun defaultGlobalCommandsDir(context: RuntimeContext): Path = context.userHome / ".config" / "knosh" / "commands"

/**
 * Writes a JSON file containing all [KnoshConfig] defaults to the appropriate location.
 *
 * @param global when `true` writes to the global config file; when `false` writes to the local config file
 * @param context the runtime context supplying the [FileSystem] and the home/working directories that anchor the
 *   default config-file locations
 * @return the [Path] that was written
 * @throws ConfigInitException if the file already exists or a disk I/O error occurs
 */
public fun writeDefaultConfig(global: Boolean, context: RuntimeContext): Path {
  val target = if (global) defaultGlobalConfigFile(context) else defaultLocalConfigFile(context)
  val fileSystem = context.fileSystem

  if (fileSystem.exists(target)) {
    throw ConfigInitException("Config file already exists: $target")
  }

  return try {
    target.parent?.let { fileSystem.createDirectories(it) }
    fileSystem.write(target) { writeUtf8(prettyJson.encodeToString(KnoshConfig())) }
    target
  } catch (e: OkioIOException) {
    throw ConfigInitException("Failed to write config file '$target': ${e.message}", e)
  }
}

/**
 * Creates the global agents directory, creating any missing parent directories.
 *
 * This operation is idempotent: if the directory already exists the function succeeds silently.
 *
 * @param context the runtime context supplying the [FileSystem] and the home directory that anchors the directory
 * @return the [Path] of the created (or already-existing) directory
 * @throws ConfigInitException if a disk I/O error prevents directory creation
 */
public fun createGlobalAgentsDir(context: RuntimeContext): Path =
  createDirectory(defaultGlobalAgentsDir(context), "agents", context.fileSystem)

/**
 * Creates the global commands directory, creating any missing parent directories.
 *
 * This operation is idempotent: if the directory already exists the function succeeds silently.
 *
 * @param context the runtime context supplying the [FileSystem] and the home directory that anchors the directory
 * @return the [Path] of the created (or already-existing) directory
 * @throws ConfigInitException if a disk I/O error prevents directory creation
 */
public fun createGlobalCommandsDir(context: RuntimeContext): Path =
  createDirectory(defaultGlobalCommandsDir(context), "commands", context.fileSystem)

private fun createDirectory(target: Path, label: String, fileSystem: FileSystem): Path =
  try {
    fileSystem.createDirectories(target)
    target
  } catch (e: OkioIOException) {
    throw ConfigInitException("Failed to create $label directory '$target': ${e.message}", e)
  }

/**
 * Copies pre-packaged command files to [commandsDir], skipping any that already exist.
 *
 * This operation is additive: existing files are never overwritten. Only the newly written paths are returned.
 *
 * @param commands a map of filename to file content for each bundled command
 * @param commandsDir the directory to install commands into
 * @param fileSystem the [FileSystem] to use; defaults to [FileSystem.SYSTEM]
 * @return the list of [Path]s that were newly written
 * @throws ConfigInitException if a disk I/O error occurs while writing a file
 */
public fun installPrepackagedCommands(
  commands: Map<String, String>,
  commandsDir: Path,
  fileSystem: FileSystem = FileSystem.SYSTEM,
): List<Path> {
  val copied = mutableListOf<Path>()

  for ((filename, content) in commands) {
    val target = commandsDir / filename

    if (!fileSystem.exists(target)) {
      try {
        fileSystem.write(target) { writeUtf8(content) }
      } catch (e: OkioIOException) {
        throw ConfigInitException("Failed to write bundled command '$filename': ${e.message}", e)
      }

      copied += target
    }
  }

  return copied
}
