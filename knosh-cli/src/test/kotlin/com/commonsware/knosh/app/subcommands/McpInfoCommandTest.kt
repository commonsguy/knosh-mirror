package com.commonsware.knosh.app.subcommands

import com.commonsware.knosh.agents.McpProbedParameter
import com.commonsware.knosh.agents.McpProbedTool
import com.commonsware.knosh.api.McpProbe
import com.commonsware.knosh.api.McpServerSummary
import com.github.ajalt.clikt.command.test
import de.infix.testBalloon.framework.core.testSuite
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain

private fun localSummary(
  name: String = "github",
  enabled: Boolean = true,
  effectiveEnabled: Boolean = true,
  overridden: Boolean = false,
) =
  McpServerSummary(
    name = name,
    type = "local",
    command = listOf("gh", "mcp"),
    enabled = enabled,
    environmentCount = 0,
    url = null,
    headerCount = 0,
    timeout = 30,
    effectiveEnabled = effectiveEnabled,
    overridden = overridden,
  )

private fun remoteSummary(name: String = "remote-server") =
  McpServerSummary(
    name = name,
    type = "remote",
    command = emptyList(),
    enabled = true,
    environmentCount = 0,
    url = "https://example.com/mcp",
    headerCount = 1,
    timeout = null,
    effectiveEnabled = true,
    overridden = false,
  )

private fun testMcpInfo(probe: McpProbe): McpInfo = McpInfo(executor = { _, _, _, _ -> probe })

val McpInfoCommandTest by testSuite {
  test("mcp-info --help exits with code 0") {
    val result = McpInfo().test("--help")

    result.statusCode shouldBe 0
  }

  test("mcp-info reachable exits 0 and shows both the namespaced and raw tool name forms") {
    val tool =
      McpProbedTool(
        namespacedName = "github_search",
        rawName = "search",
        description = "Searches GitHub",
        requiredParameters = listOf(McpProbedParameter("query", "STRING", "the search query")),
        optionalParameters = emptyList(),
      )
    val probe = McpProbe.Reachable(localSummary(), agentId = null, tools = listOf(tool))
    val result = testMcpInfo(probe).test("github")

    result.statusCode shouldBe 0
    result.output shouldContain "github_search"
    result.output shouldContain "search"
  }

  test("mcp-info --verbose adds parameters while the default does not") {
    val tool =
      McpProbedTool(
        namespacedName = "github_search",
        rawName = "search",
        description = "Searches GitHub",
        requiredParameters = listOf(McpProbedParameter("query", "STRING", "the search query")),
        optionalParameters = emptyList(),
      )
    val probe = McpProbe.Reachable(localSummary(), agentId = null, tools = listOf(tool))

    val terseResult = testMcpInfo(probe).test("github")
    val verboseResult = testMcpInfo(probe).test("github --verbose")

    terseResult.output shouldNotContain "query"
    verboseResult.output shouldContain "query"
    verboseResult.output shouldContain "STRING"
  }

  test("mcp-info unreachable exits 1 and shows the server block and the failure message") {
    val probe = McpProbe.Unreachable(localSummary(), agentId = null, message = "no such command")
    val result = testMcpInfo(probe).test("github")

    result.statusCode shouldBe 1
    result.output shouldContain "github"
    result.output shouldContain "no such command"
  }

  test("mcp-info refused exits 1 and shows the server block and a --force hint") {
    val probe = McpProbe.Refused(localSummary(enabled = false, effectiveEnabled = false), agentId = "reviewer")
    val result = testMcpInfo(probe).test("github")

    result.statusCode shouldBe 1
    result.output shouldContain "github"
    result.output shouldContain "--force"
  }

  test("mcp-info default executor probes against the real KnoshApi") {
    val result = McpInfo().test("nonexistent-knosh-xyz-test-server")

    result.statusCode shouldBe 1
  }

  test("mcp-info unknown handle exits 1 and lists known handles") {
    val probe = McpProbe.UnknownServer("nonexistent", listOf("github", "jira"))
    val result = testMcpInfo(probe).test("nonexistent")

    result.statusCode shouldBe 1
    result.output shouldContain "nonexistent"
    result.output shouldContain "github"
    result.output shouldContain "jira"
  }

  test("mcp-info --force threads through to the executor") {
    var receivedForce = false

    McpInfo(
        executor = { _, _, force, _ ->
          receivedForce = force
          McpProbe.Reachable(localSummary(), agentId = null, tools = emptyList())
        }
      )
      .test("github --force")

    receivedForce shouldBe true
  }

  test("mcp-info never prints header names or values for a remote server") {
    val probe = McpProbe.Reachable(remoteSummary(), agentId = null, tools = emptyList())
    val result = testMcpInfo(probe).test("remote-server")

    result.output shouldNotContain "Authorization"
    result.output shouldNotContain "Bearer"
  }

  test("mcp-info threads --agent and --timeoutSeconds through to the executor") {
    var receivedAgentId: String? = null
    var receivedTimeout: Int? = null

    McpInfo(
        executor = { _, agentId, _, timeoutOverrideSeconds ->
          receivedAgentId = agentId
          receivedTimeout = timeoutOverrideSeconds
          McpProbe.Reachable(localSummary(), agentId = agentId, tools = emptyList())
        }
      )
      .test("github --agent reviewer --timeoutSeconds 15")

    receivedAgentId shouldBe "reviewer"
    receivedTimeout shouldBe 15
  }

  test("mcp-info rejects a non-positive --timeoutSeconds") {
    val result =
      testMcpInfo(McpProbe.Reachable(localSummary(), agentId = null, tools = emptyList()))
        .test("github --timeoutSeconds 0")

    result.statusCode shouldBe 1
  }

  test("mcp-info reports zero tools as a success, not a failure") {
    val probe = McpProbe.Reachable(localSummary(), agentId = null, tools = emptyList())
    val result = testMcpInfo(probe).test("github")

    result.statusCode shouldBe 0
    result.output shouldContain "0"
  }
}
