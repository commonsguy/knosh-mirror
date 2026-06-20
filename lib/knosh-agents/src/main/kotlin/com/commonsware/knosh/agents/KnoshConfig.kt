package com.commonsware.knosh.agents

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
import okio.Path.Companion.toPath

@Serializable
internal data class KnoshConfig(
  val agentsDir: String = "~/.config/knosh/agents",
  val anthropicApiKey: String? = null,
  val commandsDir: String = "~/.config/knosh/commands",
  val defaultAgentId: String? = null,
  val mistralApiKey: String? = null,
  val ollamaURL: String = "http://localhost:11434",
  val openAiApiKey: String? = null,
)

private val json = Json { ignoreUnknownKeys = true }

/** The default global config file location: `~/.config/knosh/knosh.json`. */
public val defaultGlobalConfigFile: Path = System.getProperty("user.home").toPath() / ".config" / "knosh" / "knosh.json"

/** The default local config file location: `.knosh.json` in the current working directory. */
public val defaultLocalConfigFile: Path = System.getProperty("user.dir").toPath() / ".knosh.json"

internal suspend fun loadKnoshConfig(
  globalConfigFile: Path = defaultGlobalConfigFile,
  localConfigFile: Path = defaultLocalConfigFile,
  fileSystem: FileSystem = FileSystem.SYSTEM,
  dispatcher: CoroutineDispatcher = Dispatchers.IO,
): KnoshConfig =
  withContext(dispatcher) {
    val globalEntries = readJsonEntries(globalConfigFile, fileSystem, strict = true)
    val localEntries = readJsonEntries(localConfigFile, fileSystem, strict = false)

    json.decodeFromJsonElement<KnoshConfig>(JsonObject(globalEntries + localEntries))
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
