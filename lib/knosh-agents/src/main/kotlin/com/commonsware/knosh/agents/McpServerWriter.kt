package com.commonsware.knosh.agents

import dev.drewhamilton.poko.Poko
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.encodeToJsonElement
import okio.FileSystem
import okio.IOException as OkioIOException
import okio.Path

private const val REMOTE_TYPE = "remote"
private const val LOCAL_TYPE = "local"

private val readJson = Json { ignoreUnknownKeys = true }
private val entryEncoder = Json {
  encodeDefaults = false
  explicitNulls = false
}
private val writeJson = Json { prettyPrint = true }

/**
 * The primitive fields needed to build a new [McpServerConfig] entry, kept separate from that internal type so a
 * different Gradle module (`lib/knosh-api`) can build one without depending on internal declarations.
 *
 * @property command the server's argv, for a local server; mutually exclusive with [commandLine]
 * @property commandLine the server's command as a single string, for a local server; mutually exclusive with [command]
 * @property url the remote server's URL; a non-null value is what makes the server remote
 * @property environment environment variables for a local server
 * @property headers HTTP headers for a remote server
 * @property timeout the server's timeout in seconds, or `null` for none
 * @property required whether a startup failure is fatal
 * @property enabled whether the server is active
 */
@Poko
public class McpServerSpec(
  public val command: List<String>? = null,
  public val commandLine: String? = null,
  public val url: String? = null,
  public val environment: Map<String, String> = emptyMap(),
  public val headers: Map<String, String> = emptyMap(),
  public val timeout: Int? = null,
  public val required: Boolean = false,
  public val enabled: Boolean = true,
)

/**
 * The outcome of a successful [writeMcpServer] call.
 *
 * @property path the config file that was written
 * @property name the MCP server's name
 * @property entryJson the pretty-printed JSON of the entry that was spliced into [path], for echoing back to the user
 * @property replaced `true` when this write overwrote an existing entry of the same [name]
 */
@Poko
public class McpServerWriteResult(
  public val path: Path,
  public val name: String,
  public val entryJson: String,
  public val replaced: Boolean,
)

/**
 * Splices a new MCP server entry into [configFile]'s `mcp` object, leaving every other key untouched.
 *
 * The file is read, the new entry is validated by constructing an [McpServerConfig] from [spec], and the whole
 * resulting top-level object is decoded as a [KnoshConfig] before anything is written, so this function never leaves
 * [configFile] in a state Knosh itself could not load back. If [configFile] does not exist, it is created containing
 * just the new `mcp` entry.
 *
 * @param configFile the config file to update
 * @param name the MCP server's name, used as its key under `mcp`
 * @param spec the server's fields; a non-null [McpServerSpec.url] makes the server remote, otherwise local
 * @param force when `true`, an existing entry of the same [name] is replaced; when `false`, it is a
 *   [ConfigInitException]
 * @param fileSystem the [FileSystem] to read and write through
 * @return the [McpServerWriteResult] describing what was written
 * @throws ConfigInitException if [configFile] exists but cannot be parsed, [name] already exists and [force] is
 *   `false`, [spec] fails [McpServerConfig] validation, the resulting config would not decode as a [KnoshConfig], or a
 *   disk I/O error occurs
 */
public fun writeMcpServer(
  configFile: Path,
  name: String,
  spec: McpServerSpec,
  force: Boolean,
  fileSystem: FileSystem,
): McpServerWriteResult {
  val top = readTopLevel(configFile, fileSystem)
  val mcp = top["mcp"] as? JsonObject ?: JsonObject(emptyMap())
  val replaced = mcp.containsKey(name)

  if (replaced && !force) {
    throw ConfigInitException("MCP server '$name' already exists in $configFile; use --force to replace it")
  }

  val config = buildConfig(name, spec)
  val entryElement = serializeEntry(config)
  val entryJsonText = writeJson.encodeToString(entryElement)
  val updatedTop = JsonObject(top + ("mcp" to JsonObject(mcp + (name to entryElement))))

  try {
    readJson.decodeFromJsonElement<KnoshConfig>(updatedTop)
  } catch (e: IllegalArgumentException) {
    throw ConfigInitException(
      "Refusing to write $configFile: the resulting config would be invalid (${e.message}). The file was left unchanged.",
      e,
    )
  }

  writeTopLevel(configFile, updatedTop, fileSystem)

  return McpServerWriteResult(configFile, name, entryJsonText, replaced)
}

private fun buildConfig(name: String, spec: McpServerSpec): McpServerConfig =
  try {
    McpServerConfig(
      type = if (spec.url != null) REMOTE_TYPE else LOCAL_TYPE,
      command = spec.command,
      commandLine = spec.commandLine,
      enabled = spec.enabled,
      environment = spec.environment,
      url = spec.url,
      headers = spec.headers,
      timeout = spec.timeout,
      required = spec.required,
    )
  } catch (e: IllegalArgumentException) {
    throw ConfigInitException("Invalid MCP server '$name': ${e.message}", e)
  }

private fun serializeEntry(config: McpServerConfig): JsonObject {
  val encoded = entryEncoder.encodeToJsonElement(McpServerConfig.serializer(), config) as JsonObject
  val ordered = linkedMapOf<String, JsonElement>("type" to JsonPrimitive(config.type))

  ordered += encoded.filterKeys { it != "type" }

  return JsonObject(ordered)
}

@Suppress("detekt.ThrowsCount")
private fun readTopLevel(file: Path, fileSystem: FileSystem): JsonObject {
  if (!fileSystem.exists(file)) return JsonObject(emptyMap())

  return try {
    val text = fileSystem.read(file) { readUtf8() }

    readJson.parseToJsonElement(text) as JsonObject
  } catch (e: OkioIOException) {
    throw ConfigInitException("Failed to read config file '$file': ${e.message}", e)
  } catch (e: SerializationException) {
    throw ConfigInitException("Failed to parse config file '$file': ${e.message}", e)
  } catch (e: ClassCastException) {
    throw ConfigInitException("Config file '$file' does not contain a JSON object", e)
  }
}

private fun writeTopLevel(file: Path, content: JsonObject, fileSystem: FileSystem) {
  try {
    file.parent?.let { fileSystem.createDirectories(it) }
    fileSystem.write(file) { writeUtf8(writeJson.encodeToString(content)) }
  } catch (e: OkioIOException) {
    throw ConfigInitException("Failed to write config file '$file': ${e.message}", e)
  }
}
