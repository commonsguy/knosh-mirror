package com.commonsware.knosh.agents

import dev.drewhamilton.poko.Poko

/**
 * A permission rule for a specific pattern within a tool.
 *
 * @property pattern the glob pattern to match against (e.g. `"*"` or a specific path)
 * @property isAllowed `true` to allow the action; `false` to deny it
 */
@Poko public class ToolPermission(public val pattern: String, public val isAllowed: Boolean)

/**
 * Parsed configuration for an OpenCode agent loaded from a Markdown file.
 *
 * @property modelProvider the model provider identifier (e.g. `"ollama"`)
 * @property modelName the model name within the provider (e.g. `"nemotron-3-nano:latest"`)
 * @property contextLength the maximum context length in tokens; defaults to `131_072L`
 * @property temperature optional sampling temperature override
 * @property steps optional maximum number of agent steps
 * @property disable whether the agent is disabled
 * @property permissions per-tool permission rules, keyed by tool name; each list is ordered by evaluation priority;
 *   only tools offered by this application are present
 * @property externalDirectories allowed/denied directory patterns outside the project root, keyed by path pattern;
 *   `true` = allow, `false` = deny
 * @property systemPrompt the system prompt extracted from the Markdown body after the frontmatter
 * @property description an optional human-readable description of the agent, from the `description` frontmatter key
 */
internal data class AgentConfig(
  val modelProvider: String,
  val modelName: String,
  val contextLength: Long,
  val temperature: Double?,
  val steps: Int?,
  val disable: Boolean,
  val permissions: Map<String, List<ToolPermission>>,
  val externalDirectories: Map<String, Boolean>,
  val systemPrompt: String,
  val description: String? = null,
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
internal class KnoshConfigException(message: String, cause: Throwable? = null) : KnoshException(message, cause)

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
