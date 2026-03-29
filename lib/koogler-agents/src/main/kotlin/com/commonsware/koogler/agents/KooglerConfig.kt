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

@Serializable
internal data class KooglerConfig(
  val agentsDir: String = "~/.config/koogler/agents",
  val anthropicApiKey: String? = null,
  val mistralApiKey: String? = null,
  val ollamaURL: String = "http://localhost:11434",
  val openAiApiKey: String? = null,
)

private val json = Json { ignoreUnknownKeys = true }

private val defaultConfigFile: Path = Path.of(System.getProperty("user.home"), ".config", "koogler", "koogler.json")

internal suspend fun loadKooglerConfig(
  configFile: Path = defaultConfigFile,
  dispatcher: CoroutineDispatcher = Dispatchers.IO,
): KooglerConfig =
  withContext(dispatcher) {
    if (!configFile.exists()) return@withContext KooglerConfig()
    try {
      json.decodeFromString(configFile.readText())
    } catch (e: IOException) {
      throw KooglerConfigException("Failed to read Koogler config file '$configFile': ${e.message}", e)
    } catch (e: SerializationException) {
      throw KooglerConfigException("Failed to parse Koogler config file '$configFile': ${e.message}", e)
    }
  }
