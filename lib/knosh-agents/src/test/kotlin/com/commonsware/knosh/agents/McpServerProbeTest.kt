package com.commonsware.knosh.agents

import ai.koog.agents.core.tools.ToolRegistry
import de.infix.testBalloon.framework.core.testSuite
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpStatusCode
import java.io.IOException
import kotlinx.coroutines.delay

/** A [McpToolDiscoverer] that never calls [io.modelcontextprotocol.kotlin.sdk.client.Client.listTools]. */
private val fakeDiscoverer: McpToolDiscoverer = { _, _ -> ToolRegistry.EMPTY }

/** A [McpRemoteConnector] that ignores headers and returns a fresh mock [HttpClient] paired with a fake MCP client. */
private val fakeRemoteConnector: McpRemoteConnector = { _, _ ->
  Pair(HttpClient(MockEngine { respond("", HttpStatusCode.OK) }), fakeMcpClient())
}

val McpServerProbeTest by testSuite {
  test("an unknown handle returns UnknownServer listing every configured handle") {
    val resolutions =
      listOf(
        McpServerResolution(mcpServerEntry(name = "github"), effectiveEnabled = true, overridden = false),
        McpServerResolution(mcpServerEntry(name = "jira"), effectiveEnabled = true, overridden = false),
      )

    val result =
      probeOneMcpServer(
        "nonexistent",
        resolutions,
        agentId = null,
        force = false,
        timeoutOverrideSeconds = null,
        discoverer = fakeDiscoverer,
      )

    result as McpProbeResult.UnknownServer
    result.name shouldBe "nonexistent"
    result.knownNames shouldBe listOf("github", "jira")
  }

  test("a disabled server is refused without opening anything") {
    val entry = mcpServerEntry(name = "github")
    val resolutions = listOf(McpServerResolution(entry, effectiveEnabled = false, overridden = false))
    var launched = false

    val result =
      probeOneMcpServer(
        "github",
        resolutions,
        agentId = "reviewer",
        force = false,
        timeoutOverrideSeconds = null,
        launcher = {
          launched = true
          FakeProcess()
        },
        discoverer = fakeDiscoverer,
      )

    result as McpProbeResult.Refused
    result.server.server.name shouldBe "github"
    result.agentId shouldBe "reviewer"
    launched shouldBe false
  }

  test("force probes a disabled server instead of refusing") {
    val entry = mcpServerEntry(name = "github")
    val resolutions = listOf(McpServerResolution(entry, effectiveEnabled = false, overridden = false))

    val result =
      probeOneMcpServer(
        "github",
        resolutions,
        agentId = null,
        force = true,
        timeoutOverrideSeconds = null,
        launcher = { FakeProcess(alive = true) },
        connector = { fakeMcpClient() },
        discoverer = fakeDiscoverer,
      )

    result as McpProbeResult.Reachable
  }

  test("a reachable server reports its discovered tools and closes the session afterward") {
    val entry = mcpServerEntry(name = "github")
    val resolutions = listOf(McpServerResolution(entry, effectiveEnabled = true, overridden = false))
    val process = FakeProcess(alive = true)

    val result =
      probeOneMcpServer(
        "github",
        resolutions,
        agentId = null,
        force = false,
        timeoutOverrideSeconds = null,
        launcher = { process },
        connector = { fakeMcpClient() },
        discoverer = { _, _ -> ToolRegistry { tools(listOf(StubMcpTool("search"))) } },
      )

    result as McpProbeResult.Reachable
    result.tools.size shouldBe 1
    result.tools.first().namespacedName shouldBe "github_search"
    result.tools.first().rawName shouldBe "search"
    process.destroyCount shouldBe 1
  }

  test("a failure to open the session is reported as Unreachable, not a stderr warning") {
    val entry = mcpServerEntry(name = "broken")
    val resolutions = listOf(McpServerResolution(entry, effectiveEnabled = true, overridden = false))

    lateinit var result: McpProbeResult
    val stderr = captureStderr {
      result =
        probeOneMcpServer(
          "broken",
          resolutions,
          agentId = null,
          force = false,
          timeoutOverrideSeconds = null,
          launcher = { throw IOException("no such command") },
          discoverer = fakeDiscoverer,
        )
    }

    val unreachable = result as McpProbeResult.Unreachable
    unreachable.message shouldContain "no such command"
    stderr shouldBe ""
  }

  test("§3: a local spawn failure is reported as Unreachable") {
    val entry = mcpServerEntry(name = "broken")
    val resolutions = listOf(McpServerResolution(entry, effectiveEnabled = true, overridden = false))

    val result =
      probeOneMcpServer(
        "broken",
        resolutions,
        agentId = null,
        force = false,
        timeoutOverrideSeconds = null,
        launcher = { throw IOException("no such command") },
        discoverer = fakeDiscoverer,
      )

    result as McpProbeResult.Unreachable
    result.message shouldContain "no such command"
  }

  test("§3: a handshake failure is reported as Unreachable") {
    val entry = mcpServerEntry(name = "broken")
    val resolutions = listOf(McpServerResolution(entry, effectiveEnabled = true, overridden = false))

    val result =
      probeOneMcpServer(
        "broken",
        resolutions,
        agentId = null,
        force = false,
        timeoutOverrideSeconds = null,
        launcher = { FakeProcess(alive = true) },
        connector = { throw IOException("handshake failed") },
        discoverer = fakeDiscoverer,
      )

    result as McpProbeResult.Unreachable
    result.message shouldContain "handshake failed"
  }

  test("§3: exceeding the startup budget is reported as Unreachable") {
    val entry = mcpServerEntry(name = "slow", timeout = 1)
    val resolutions = listOf(McpServerResolution(entry, effectiveEnabled = true, overridden = false))
    val process = FakeProcess(alive = true)

    val result =
      probeOneMcpServer(
        "slow",
        resolutions,
        agentId = null,
        force = false,
        timeoutOverrideSeconds = null,
        launcher = { process },
        connector = {
          delay(1500)
          fakeMcpClient()
        },
        discoverer = fakeDiscoverer,
      )

    result as McpProbeResult.Unreachable
    process.destroyCount shouldBe 1
  }

  test("§3: an unset {env:VAR} remote header is reported as Unreachable, naming the header and variable") {
    val entry = remoteMcpServerEntry(name = "remote-broken", headers = mapOf("Authorization" to "{env:MISSING}"))
    val resolutions = listOf(McpServerResolution(entry, effectiveEnabled = true, overridden = false))

    val result =
      probeOneMcpServer(
        "remote-broken",
        resolutions,
        agentId = null,
        force = false,
        timeoutOverrideSeconds = null,
        remoteConnector = fakeRemoteConnector,
        discoverer = fakeDiscoverer,
        envLookup = { null },
      )

    result as McpProbeResult.Unreachable
    result.message shouldContain "Authorization"
    result.message shouldContain "MISSING"
  }

  test("§3: a tool discovery failure is reported as Unreachable") {
    val entry = mcpServerEntry(name = "broken")
    val resolutions = listOf(McpServerResolution(entry, effectiveEnabled = true, overridden = false))

    val result =
      probeOneMcpServer(
        "broken",
        resolutions,
        agentId = null,
        force = false,
        timeoutOverrideSeconds = null,
        launcher = { FakeProcess(alive = true) },
        connector = { fakeMcpClient() },
        discoverer = { _, _ -> throw IOException("discovery failed") },
      )

    result as McpProbeResult.Unreachable
    result.message shouldContain "discovery failed"
  }
}
