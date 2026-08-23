package com.commonsware.knosh.api

import com.commonsware.knosh.agents.ConfigInitException
import com.commonsware.knosh.agents.McpServerSpec
import com.commonsware.knosh.agents.defaultGlobalConfigFile
import com.commonsware.knosh.agents.defaultLocalConfigFile
import com.commonsware.knosh.agents.writeMcpServer
import com.commonsware.knosh.common.RuntimeContext
import dev.drewhamilton.poko.Poko
import okio.Path

/**
 * The result of attempting to add an MCP server entry to a Knosh config file.
 *
 * @see addMcpServer
 */
public sealed interface AddMcpResult {
  /** The MCP server entry was written successfully. */
  @Poko
  public class Success(
    public val path: Path,
    public val name: String,
    public val entryJson: String,
    public val replaced: Boolean,
  ) : AddMcpResult

  /** The MCP server entry could not be written. */
  @Poko public class Failure(public val message: String) : AddMcpResult
}

/**
 * Adds an MCP server entry to a Knosh config file.
 *
 * @param name the MCP server's name, used as its key under `mcp`
 * @param spec the server's fields; a non-null [McpServerSpec.url] makes the server remote, otherwise local
 * @param global when `true` targets the global config file; when `false` targets the local (project-level) config file
 * @param context the runtime context supplying the [okio.FileSystem] and the home/working directories used for all I/O
 *   and default config locations
 * @param force when `true`, an existing entry of the same [name] is replaced; when `false`, a pre-existing entry of the
 *   same [name] results in [AddMcpResult.Failure]
 * @return [AddMcpResult.Success] with the written [Path], the server [name], the serialized entry JSON, and whether an
 *   existing entry was replaced; or [AddMcpResult.Failure] with a human-readable message
 */
public fun addMcpServer(
  name: String,
  spec: McpServerSpec,
  global: Boolean,
  context: RuntimeContext,
  force: Boolean = false,
): AddMcpResult {
  val configPath = if (global) defaultGlobalConfigFile(context) else defaultLocalConfigFile(context)

  return try {
    val result = writeMcpServer(configPath, name, spec, force, context.fileSystem)

    AddMcpResult.Success(result.path, result.name, result.entryJson, result.replaced)
  } catch (e: ConfigInitException) {
    @Suppress("UnsafeCallOnNullableType") AddMcpResult.Failure(e.message!!)
  }
}
