package com.commonsware.knosh.agents

import ai.koog.agents.core.tools.ToolBase
import ai.koog.agents.core.tools.ToolParameterDescriptor
import dev.drewhamilton.poko.Poko

/**
 * The outcome of probing one configured MCP server via `AIAgentFactory.probeMcpServer`.
 *
 * @see McpProbeResult.UnknownServer
 * @see McpProbeResult.Refused
 * @see McpProbeResult.Unreachable
 * @see McpProbeResult.Reachable
 */
public sealed interface McpProbeResult {
  /**
   * No configured server matched the requested handle.
   *
   * @property name the requested, unmatched server handle
   * @property knownNames every configured server handle, for the caller to suggest alternatives
   */
  @Poko public class UnknownServer(public val name: String, public val knownNames: List<String>) : McpProbeResult

  /**
   * The matched server is effectively disabled and the probe was not forced.
   *
   * @property server the matched server's resolution
   * @property agentId the resolved agent id the refusal was evaluated for, or `null` for the global-only view
   */
  @Poko public class Refused(public val server: McpServerResolution, public val agentId: String?) : McpProbeResult

  /**
   * Opening a session for the matched server failed.
   *
   * @property server the matched server's resolution
   * @property agentId the resolved agent id the probe was evaluated for, or `null` for the global-only view
   * @property message the failure's message
   */
  @Poko
  public class Unreachable(
    public val server: McpServerResolution,
    public val agentId: String?,
    public val message: String,
  ) : McpProbeResult

  /**
   * The matched server was reached and its tools discovered.
   *
   * @property server the matched server's resolution
   * @property agentId the resolved agent id the probe was evaluated for, or `null` for the global-only view
   * @property tools the server's discovered tools, as exposed by the server itself
   */
  @Poko
  public class Reachable(
    public val server: McpServerResolution,
    public val agentId: String?,
    public val tools: List<McpProbedTool>,
  ) : McpProbeResult
}

/**
 * One tool discovered from a probed MCP server.
 *
 * @property namespacedName the tool's name as an agent sees it, `"<serverHandle>_<rawName>"`
 * @property rawName the tool's name as the MCP server itself calls it
 * @property description the tool's description
 * @property requiredParameters the tool's required parameters
 * @property optionalParameters the tool's optional parameters
 */
@Poko
public class McpProbedTool(
  public val namespacedName: String,
  public val rawName: String,
  public val description: String,
  public val requiredParameters: List<McpProbedParameter>,
  public val optionalParameters: List<McpProbedParameter>,
)

/**
 * One parameter of a [McpProbedTool].
 *
 * @property name the parameter's name
 * @property type the parameter's type, as [ai.koog.agents.core.tools.ToolParameterType.name]
 * @property description the parameter's description
 */
@Poko public class McpProbedParameter(public val name: String, public val type: String, public val description: String)

/**
 * Resolves [name] against [resolutions], then opens, discovers, and closes a session for it, reporting every outcome as
 * a [McpProbeResult]. Unlike [openMcpSessions], a startup failure is never swallowed as a warning — it is reported as
 * [McpProbeResult.Unreachable].
 *
 * @param name the server handle to probe
 * @param resolutions every configured server's resolution, as returned by `AIAgentFactory.resolveMcpServers`
 * @param agentId the resolved agent id the resolutions were evaluated for, or `null` for the global-only view
 * @param force when `true`, probes an effectively-disabled server instead of returning [McpProbeResult.Refused]
 * @param timeoutOverrideSeconds when non-null, replaces the matched server's own startup timeout budget
 * @param launcher spawns the process for a local server; production default starts the server's command
 * @param connector builds and connects the MCP client over a spawned local process's stdio
 * @param remoteConnector connects the MCP client to a remote server over Streamable HTTP
 * @param discoverer fetches a connected server's tools
 * @param envLookup reads an environment variable by name, used to resolve `{env:VAR}` remote header values
 * @return the [McpProbeResult] for [name]
 */
internal suspend fun probeOneMcpServer(
  name: String,
  resolutions: List<McpServerResolution>,
  agentId: String?,
  force: Boolean,
  timeoutOverrideSeconds: Int?,
  launcher: McpProcessLauncher = ::launchMcpProcess,
  connector: McpClientConnector = ::connectMcpClient,
  remoteConnector: McpRemoteConnector = ::connectRemoteMcpClient,
  discoverer: McpToolDiscoverer = ::discoverMcpTools,
  envLookup: (String) -> String? = System::getenv,
): McpProbeResult {
  val matched =
    resolutions.firstOrNull { it.server.name == name }
      ?: return McpProbeResult.UnknownServer(name, resolutions.map { it.server.name })

  if (!matched.effectiveEnabled && !force) return McpProbeResult.Refused(matched, agentId)

  var session: McpSession? = null

  return try {
    val opened =
      openSingleMcpSession(
        matched.server,
        launcher,
        connector,
        remoteConnector,
        discoverer,
        envLookup,
        timeoutOverrideSeconds,
      )

    session = opened

    McpProbeResult.Reachable(matched, agentId, opened.toolRegistry.tools.map { it.toProbedTool() })
  } catch (expected: Exception) {
    McpProbeResult.Unreachable(matched, agentId, expected.message ?: expected.toString())
  } finally {
    session?.close()
  }
}

/**
 * Projects a namespaced MCP tool into its [McpProbedTool] view, reading the raw name off its
 * [McpToolNamespaceDecorator].
 */
private fun ToolBase<*, *>.toProbedTool(): McpProbedTool {
  val rawName = (this as McpToolNamespaceDecorator<*, *>).rawName

  return McpProbedTool(
    namespacedName = descriptor.name,
    rawName = rawName,
    description = descriptor.description,
    requiredParameters = descriptor.requiredParameters.map { it.toProbedParameter() },
    optionalParameters = descriptor.optionalParameters.map { it.toProbedParameter() },
  )
}

private fun ToolParameterDescriptor.toProbedParameter() =
  McpProbedParameter(name = name, type = type.name, description = description)
