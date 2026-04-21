package com.commonsware.koogler.agents

import java.io.IOException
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
 * Writes a JSON file containing all [KooglerConfig] defaults to the appropriate location.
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
    target.writeText(prettyJson.encodeToString(KooglerConfig()))
    target
  } catch (e: IOException) {
    throw ConfigInitException("Failed to write config file '$target': ${e.message}", e)
  }
}
