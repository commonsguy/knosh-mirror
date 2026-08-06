package com.commonsware.knosh.agents

import de.infix.testBalloon.framework.core.TestCompartment
import de.infix.testBalloon.framework.core.testSuite
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.ktor.server.cio.CIO
import io.ktor.server.engine.embeddedServer
import io.ktor.server.request.header
import io.modelcontextprotocol.kotlin.sdk.server.Server
import io.modelcontextprotocol.kotlin.sdk.server.ServerOptions
import io.modelcontextprotocol.kotlin.sdk.server.mcpStreamableHttp
import io.modelcontextprotocol.kotlin.sdk.types.CallToolResult
import io.modelcontextprotocol.kotlin.sdk.types.Implementation
import io.modelcontextprotocol.kotlin.sdk.types.ServerCapabilities
import io.modelcontextprotocol.kotlin.sdk.types.TextContent

private const val AUTH_ENV_VAR = "KNOSH_TEST_MCP_TOKEN"
private const val AUTH_TOKEN = "secret-token-123"

// Real HTTP I/O needs a real-time dispatcher, for the same reason McpSessionOpenerRealHandshakeTest needs it for
// spawned-process stdio: the default virtual-time test scope auto-advances past `withTimeout` while blocked on real,
// non-virtual-clock-tracked I/O.
val RemoteMcpSessionOpenerRealHandshakeTest by
  testSuite(compartment = { TestCompartment.RealTime }) {
    test("openMcpSessions connects over Streamable HTTP with the resolved Authorization header") {
      var observedAuthorization: String? = null

      val server =
        embeddedServer(CIO, port = 0) {
          mcpStreamableHttp {
            observedAuthorization = call.request.header("Authorization")

            val mcpServer =
              Server(
                Implementation(name = "fake-remote-server", version = "1"),
                ServerOptions(ServerCapabilities(tools = ServerCapabilities.Tools())),
              )

            mcpServer.addTool(name = "ping", description = "returns pong") {
              CallToolResult(content = listOf(TextContent("pong")))
            }

            mcpServer
          }
        }

      server.startSuspend(wait = false)

      try {
        val port = server.engine.resolvedConnectors().first().port
        val entry =
          remoteMcpServerEntry(
            name = "fake-remote-mcp",
            url = "http://127.0.0.1:$port/mcp",
            headers = mapOf("Authorization" to "{env:$AUTH_ENV_VAR}"),
          )
        val resolution = McpServerResolution(entry, effectiveEnabled = true, overridden = false)

        val sessionSet =
          openMcpSessions(listOf(resolution), envLookup = { if (it == AUTH_ENV_VAR) AUTH_TOKEN else null })

        sessionSet.size shouldBe 1
        sessionSet.allAlive shouldBe true
        sessionSet.toolRegistry.getToolOrNull("fake-remote-mcp_ping") shouldNotBe null

        sessionSet.close()

        observedAuthorization shouldBe AUTH_TOKEN
      } finally {
        server.stopSuspend()
      }
    }
  }
