package com.commonsware.knosh.api

import com.commonsware.knosh.agents.McpProbeResult
import com.commonsware.knosh.agents.McpProbedTool
import dev.drewhamilton.poko.Poko

/**
 * The api-level outcome of probing one configured MCP server via `KnoshApi.probeMcpServer`.
 *
 * @see McpProbe.UnknownServer
 * @see McpProbe.Refused
 * @see McpProbe.Unreachable
 * @see McpProbe.Reachable
 */
public sealed interface McpProbe {
  /**
   * No configured server matched the requested handle.
   *
   * @property name the requested, unmatched server handle
   * @property knownNames every configured server handle, for the caller to suggest alternatives
   */
  @Poko public class UnknownServer(public val name: String, public val knownNames: List<String>) : McpProbe

  /**
   * The matched server is effectively disabled and the probe was not forced.
   *
   * @property server the matched server's summary
   * @property agentId the resolved agent id the refusal was evaluated for, or `null` for the global-only view
   */
  @Poko public class Refused(public val server: McpServerSummary, public val agentId: String?) : McpProbe

  /**
   * Opening a session for the matched server failed.
   *
   * @property server the matched server's summary
   * @property agentId the resolved agent id the probe was evaluated for, or `null` for the global-only view
   * @property message the failure's message
   */
  @Poko
  public class Unreachable(
    public val server: McpServerSummary,
    public val agentId: String?,
    public val message: String,
  ) : McpProbe

  /**
   * The matched server was reached and its tools discovered.
   *
   * @property server the matched server's summary
   * @property agentId the resolved agent id the probe was evaluated for, or `null` for the global-only view
   * @property tools the server's discovered tools, as exposed by the server itself
   */
  @Poko
  public class Reachable(
    public val server: McpServerSummary,
    public val agentId: String?,
    public val tools: List<McpProbedTool>,
  ) : McpProbe
}

/** Projects an agents-level [McpProbeResult] into its api-level [McpProbe] view. */
internal fun McpProbeResult.toMcpProbe(): McpProbe =
  when (this) {
    is McpProbeResult.UnknownServer -> McpProbe.UnknownServer(name, knownNames)
    is McpProbeResult.Refused -> McpProbe.Refused(server.toMcpServerSummary(), agentId)
    is McpProbeResult.Unreachable -> McpProbe.Unreachable(server.toMcpServerSummary(), agentId, message)
    is McpProbeResult.Reachable -> McpProbe.Reachable(server.toMcpServerSummary(), agentId, tools)
  }
