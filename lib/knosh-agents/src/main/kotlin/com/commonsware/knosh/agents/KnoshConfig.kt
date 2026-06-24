package com.commonsware.knosh.agents

import com.commonsware.knosh.common.RuntimeContext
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

private const val DEFAULT_GLOB_MAX_FILES = 100
private const val DEFAULT_GREP_MAX_MATCHES = 100
private const val DEFAULT_TEXT_READ_MAX_BYTES = 50 * 1024
private const val DEFAULT_WEB_FETCH_MAX_BYTES = 128 * 1024

/**
 * Configurable upper bounds on the size of tool responses, surfaced through [KnoshConfig.toolLimits]. Every value must
 * be greater than zero; constructing an instance with a non-positive value throws [IllegalArgumentException].
 *
 * @property globMaxFiles the maximum number of files the `glob` tool returns before truncating; defaults to 100
 * @property grepMaxMatches the maximum number of matches the `grep` tool returns before truncating; defaults to 100
 * @property textReadMaxBytes the maximum number of output bytes the `text-read` tool emits; defaults to 51200 (50 KB)
 * @property webFetchMaxBytes the maximum number of UTF-8 bytes of content the `web-fetch` tool returns; defaults to
 *   131072 (128 KB, roughly 32K tokens)
 */
@Serializable
internal data class ToolLimits(
  val globMaxFiles: Int = DEFAULT_GLOB_MAX_FILES,
  val grepMaxMatches: Int = DEFAULT_GREP_MAX_MATCHES,
  val textReadMaxBytes: Int = DEFAULT_TEXT_READ_MAX_BYTES,
  val webFetchMaxBytes: Int = DEFAULT_WEB_FETCH_MAX_BYTES,
) {
  init {
    require(globMaxFiles > 0) { "globMaxFiles must be greater than 0, got $globMaxFiles" }
    require(grepMaxMatches > 0) { "grepMaxMatches must be greater than 0, got $grepMaxMatches" }
    require(textReadMaxBytes > 0) { "textReadMaxBytes must be greater than 0, got $textReadMaxBytes" }
    require(webFetchMaxBytes > 0) { "webFetchMaxBytes must be greater than 0, got $webFetchMaxBytes" }
  }
}

@Serializable
internal data class KnoshConfig(
  val agentsDir: String = "~/.config/knosh/agents",
  val anthropicApiKey: String? = null,
  val commandsDir: String = "~/.config/knosh/commands",
  val defaultAgentId: String? = null,
  val mistralApiKey: String? = null,
  val ollamaURL: String = "http://localhost:11434",
  val openAiApiKey: String? = null,
  val toolLimits: ToolLimits = ToolLimits(),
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
): KnoshConfig =
  withContext(dispatcher) {
    val globalEntries = readJsonEntries(globalConfigFile, fileSystem, strict = true)
    val localEntries = readJsonEntries(localConfigFile, fileSystem, strict = false)

    decodeKnoshConfig(JsonObject(globalEntries + localEntries))
  }

// SerializationException is a subtype of IllegalArgumentException, so a single catch covers both
// structural decode failures and the require() validation in ToolLimits.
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
