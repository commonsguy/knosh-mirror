package com.commonsware.knosh.agents

import com.commonsware.knosh.common.RuntimeContext
import com.commonsware.knosh.tools.ToolLimits
import com.commonsware.knosh.tools.WebFetchConfig
import java.nio.file.attribute.PosixFilePermission
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.decodeFromJsonElement
import okio.FileSystem
import okio.IOException as OkioIOException
import okio.Path

@Serializable
internal data class KnoshConfig(
  val agentsDir: String = "~/.config/knosh/agents",
  val anthropicApiKey: String? = null,
  val commandsDir: String = "~/.config/knosh/commands",
  val defaultAgentId: String? = null,
  val mcp: Map<String, McpServerConfig> = emptyMap(),
  val mistralApiKey: String? = null,
  val ollamaURL: String = "http://localhost:11434",
  val openAiApiKey: String? = null,
  val toolLimits: ToolLimits = ToolLimits(),
  val webFetch: WebFetchConfig = WebFetchConfig(),
)

private val json = Json { ignoreUnknownKeys = true }

/**
 * The default global config file location: `~/.config/knosh/knosh.json`.
 *
 * @param context the runtime context whose [RuntimeContext.userHome] anchors the path
 * @return the default global config file path
 */
public fun defaultGlobalConfigFile(context: RuntimeContext): Path =
  context.userHome / ".config" / "knosh" / "knosh.json"

/**
 * The default local config file location: `.knosh.json` in the current working directory.
 *
 * @param context the runtime context whose [RuntimeContext.workingDir] anchors the path
 * @return the default local config file path
 */
public fun defaultLocalConfigFile(context: RuntimeContext): Path = context.workingDir / ".knosh.json"

internal suspend fun loadKnoshConfig(
  globalConfigFile: Path,
  localConfigFile: Path,
  fileSystem: FileSystem = FileSystem.SYSTEM,
  dispatcher: CoroutineDispatcher = Dispatchers.IO,
  permissions: (Path) -> Set<PosixFilePermission>? = RuntimeContext().posixPermissions,
  warn: (String) -> Unit = { System.err.println("Warning: $it") },
): KnoshConfig =
  withContext(dispatcher) {
    val globalEntries = readJsonEntries(globalConfigFile, fileSystem, strict = true)
    val localEntries = readJsonEntries(localConfigFile, fileSystem, strict = false)

    warnOnInsecureConfigPermissions(listOf(globalConfigFile, localConfigFile), permissions, warn)

    decodeKnoshConfig(JsonObject(mergeConfigEntries(globalEntries, localEntries)))
  }

// SerializationException is a subtype of IllegalArgumentException, so a single catch covers both
// structural decode failures and the require() validation in com.commonsware.knosh.tools.ToolLimits.
private fun decodeKnoshConfig(element: JsonObject): KnoshConfig =
  try {
    json.decodeFromJsonElement<KnoshConfig>(element)
  } catch (e: IllegalArgumentException) {
    throw KnoshConfigException("Invalid Knosh config: ${e.message}", e)
  }

private fun readJsonEntries(file: Path, fileSystem: FileSystem, strict: Boolean): Map<String, JsonElement> {
  if (!fileSystem.exists(file)) return emptyMap()

  return try {
    val text = fileSystem.read(file) { readUtf8() }

    (json.parseToJsonElement(text) as JsonObject).toMap()
  } catch (e: OkioIOException) {
    handleConfigReadError(file, e, strict)
  } catch (e: SerializationException) {
    handleConfigReadError(file, e, strict)
  } catch (e: ClassCastException) {
    handleConfigReadError(file, e, strict)
  }
}

private fun handleConfigReadError(file: Path, e: Exception, strict: Boolean): Map<String, JsonElement> {
  val message = "Failed to load Knosh config file '$file': ${e.message}"

  if (strict) throw KnoshConfigException(message, e)

  System.err.println("Warning: $message. Using global config only.")

  return emptyMap()
}
