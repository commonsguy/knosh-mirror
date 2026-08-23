package com.commonsware.knosh.api

import com.commonsware.knosh.agents.LocalMcpServerEntry
import com.commonsware.knosh.agents.McpProbeResult
import com.commonsware.knosh.agents.McpProbedParameter
import com.commonsware.knosh.agents.McpProbedTool
import com.commonsware.knosh.agents.McpServerResolution
import de.infix.testBalloon.framework.core.testSuite
import io.kotest.matchers.shouldBe

private fun localEntry(name: String) =
  LocalMcpServerEntry(
    name = name,
    command = listOf("bun", "x", "my-mcp"),
    enabled = true,
    environment = emptyMap(),
    timeout = 30,
    required = false,
  )

val McpProbeTest by testSuite {
  test("UnknownServer maps to McpProbe.UnknownServer with the name and known names") {
    val result = McpProbeResult.UnknownServer("nonexistent", listOf("github", "jira"))

    val probe = result.toMcpProbe()

    probe as McpProbe.UnknownServer
    probe.name shouldBe "nonexistent"
    probe.knownNames shouldBe listOf("github", "jira")
  }

  test("Refused maps to McpProbe.Refused with a populated McpServerSummary") {
    val resolution = McpServerResolution(localEntry("github"), effectiveEnabled = false, overridden = false)
    val result = McpProbeResult.Refused(resolution, agentId = "reviewer")

    val probe = result.toMcpProbe()

    probe as McpProbe.Refused
    probe.server.name shouldBe "github"
    probe.server.effectiveEnabled shouldBe false
    probe.agentId shouldBe "reviewer"
  }

  test("Unreachable maps to McpProbe.Unreachable with the message and a populated McpServerSummary") {
    val resolution = McpServerResolution(localEntry("broken"), effectiveEnabled = true, overridden = false)
    val result = McpProbeResult.Unreachable(resolution, agentId = null, message = "no such command")

    val probe = result.toMcpProbe()

    probe as McpProbe.Unreachable
    probe.server.name shouldBe "broken"
    probe.agentId.shouldBe(null)
    probe.message shouldBe "no such command"
  }

  test("Reachable maps to McpProbe.Reachable carrying the discovered tools and a populated McpServerSummary") {
    val resolution = McpServerResolution(localEntry("github"), effectiveEnabled = true, overridden = false)
    val tool =
      McpProbedTool(
        namespacedName = "github_search",
        rawName = "search",
        description = "Searches GitHub",
        requiredParameters = listOf(McpProbedParameter("query", "STRING", "the search query")),
        optionalParameters = emptyList(),
      )
    val result = McpProbeResult.Reachable(resolution, agentId = "reviewer", tools = listOf(tool))

    val probe = result.toMcpProbe()

    probe as McpProbe.Reachable
    probe.server.name shouldBe "github"
    probe.agentId shouldBe "reviewer"
    probe.tools shouldBe listOf(tool)
  }
}
