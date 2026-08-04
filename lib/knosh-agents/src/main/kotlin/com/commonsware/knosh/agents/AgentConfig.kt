package com.commonsware.knosh.agents

import com.commonsware.knosh.common.ToolPermission

/**
 * Parsed configuration for an OpenCode agent loaded from a Markdown file.
 *
 * @property modelProvider the model provider identifier (e.g. `"ollama"`)
 * @property modelName the model name within the provider (e.g. `"nemotron-3-nano:latest"`)
 * @property contextLength the maximum context length in tokens; defaults to `131_072L`
 * @property temperature optional sampling temperature override
 * @property disable whether the agent is disabled
 * @property permissions per-tool permission rules, keyed by tool name; each list is ordered by evaluation priority;
 *   only tools offered by this application are present
 * @property externalDirectories allowed/denied directory patterns outside the project root, keyed by path pattern;
 *   `true` = allow, `false` = deny
 * @property systemPrompt the system prompt extracted from the Markdown body after the frontmatter
 * @property description an optional human-readable description of the agent, from the `description` frontmatter key
 * @property mcpOverrides per-agent MCP server enabled overrides, keyed by exact server handle or glob pattern, in YAML
 *   source order; `true` = force enabled, `false` = force disabled
 */
internal data class AgentConfig(
  val modelProvider: String,
  val modelName: String,
  val contextLength: Long,
  val temperature: Double?,
  val disable: Boolean,
  val permissions: Map<String, List<ToolPermission>>,
  val externalDirectories: Map<String, Boolean>,
  val systemPrompt: String,
  val description: String? = null,
  val mcpOverrides: Map<String, Boolean> = emptyMap(),
)

/**
 * Base exception class for all Knosh errors.
 *
 * @param message description of the error
 * @param cause the underlying exception that caused this error, if any
 */
public open class KnoshException(message: String, cause: Throwable? = null) : Exception(message, cause)

/**
 * Thrown when an agent configuration file cannot be loaded or is invalid.
 *
 * @param message description of the configuration error
 * @param cause the underlying exception that caused this error, if any
 */
public class AgentConfigException(message: String, cause: Throwable? = null) : KnoshException(message, cause)

/**
 * Thrown when the Knosh global configuration file cannot be read or parsed.
 *
 * @param message description of the problem
 * @param cause the underlying exception, if any
 */
/**
 * Thrown when a Knosh configuration file cannot be read or parsed.
 *
 * @param message a human-readable description of the failure, including the file path
 * @param cause the underlying exception, if any
 */
public class KnoshConfigException(message: String, cause: Throwable? = null) : KnoshException(message, cause)

/**
 * Thrown when config initialisation fails — for example, because the target file already exists or a disk I/O error
 * occurs.
 *
 * @param message description of the failure
 * @param cause the underlying exception, if any
 */
public class ConfigInitException(message: String, cause: Throwable? = null) : KnoshException(message, cause)

/**
 * Thrown when a tool operation fails.
 *
 * @param message description of the tool error
 * @param cause the underlying exception that caused this error
 */
public class KnoshToolException(message: String, cause: Throwable) : KnoshException(message, cause)

/**
 * Thrown when a `required` MCP server fails to start (spawn, handshake, or startup timeout).
 *
 * @param message description of the startup failure, naming the server and the cause
 * @param cause the underlying exception that caused the failure
 */
public class McpServerStartupException(message: String, cause: Throwable) : KnoshException(message, cause)
