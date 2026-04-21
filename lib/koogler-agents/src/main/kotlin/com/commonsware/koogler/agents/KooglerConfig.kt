package com.commonsware.koogler.agents

import java.io.IOException
import java.nio.file.Path
import kotlin.io.path.exists
import kotlin.io.path.readText
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.decodeFromJsonElement

@Serializable
internal data class KooglerConfig(
  val agentsDir: String = "~/.config/koogler/agents",
  val anthropicApiKey: String? = null,
  val mistralApiKey: String? = null,
  val ollamaURL: String = "http://localhost:11434",
  val openAiApiKey: String? = null,
)

private val json = Json { ignoreUnknownKeys = true }

internal val defaultGlobalConfigFile: Path =
  Path.of(System.getProperty("user.home"), ".config", "koogler", "koogler.json")
internal val defaultLocalConfigFile: Path = Path.of(System.getProperty("user.dir"), ".koogler.json")

internal suspend fun loadKooglerConfig(
  globalConfigFile: Path = defaultGlobalConfigFile,
  localConfigFile: Path = defaultLocalConfigFile,
  dispatcher: CoroutineDispatcher = Dispatchers.IO,
): KooglerConfig =
  withContext(dispatcher) {
    val globalEntries = readJsonEntries(globalConfigFile, strict = true)
    val localEntries = readJsonEntries(localConfigFile, strict = false)

    json.decodeFromJsonElement<KooglerConfig>(JsonObject(globalEntries + localEntries))
  }

private fun readJsonEntries(file: Path, strict: Boolean): Map<String, JsonElement> {
  if (!file.exists()) return emptyMap()

  return try {
    val text = file.readText()
    (json.parseToJsonElement(text) as JsonObject).toMap()
  } catch (e: IOException) {
    handleConfigReadError(file, e, strict)
  } catch (e: SerializationException) {
    handleConfigReadError(file, e, strict)
  } catch (e: ClassCastException) {
    handleConfigReadError(file, e, strict)
  }
}

private fun handleConfigReadError(file: Path, e: Exception, strict: Boolean): Map<String, JsonElement> {
  val message = "Failed to load Koogler config file '$file': ${e.message}"

  if (strict) throw KooglerConfigException(message, e)

  System.err.println("Warning: $message. Using global config only.")

  return emptyMap()
}
