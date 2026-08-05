package com.commonsware.knosh.agents

import de.infix.testBalloon.framework.core.TestCompartment
import de.infix.testBalloon.framework.core.testSuite
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.modelcontextprotocol.kotlin.sdk.server.Server
import io.modelcontextprotocol.kotlin.sdk.server.ServerOptions
import io.modelcontextprotocol.kotlin.sdk.server.StdioServerTransport
import io.modelcontextprotocol.kotlin.sdk.types.CallToolResult
import io.modelcontextprotocol.kotlin.sdk.types.Implementation
import io.modelcontextprotocol.kotlin.sdk.types.ServerCapabilities
import io.modelcontextprotocol.kotlin.sdk.types.TextContent
import java.io.PipedInputStream
import java.io.PipedOutputStream
import kotlinx.io.asSink
import kotlinx.io.asSource
import kotlinx.io.buffered

// Real stdio handshake I/O needs a real-time dispatcher: the default virtual-time test scope auto-advances past
// `withTimeout` while blocked on real, non-virtual-clock-tracked pipe reads (see McpStdioSessionFunctionalTest for the
// same issue against a real ksrc process).
val McpSessionOpenerRealHandshakeTest by
  testSuite(compartment = { TestCompartment.RealTime }) {
    test("the default connector completes a real MCP handshake over a spawned process's stdio") {
      val clientToServer = PipedInputStream()
      val clientToServerOut = PipedOutputStream(clientToServer)
      val serverToClient = PipedInputStream()
      val serverToClientOut = PipedOutputStream(serverToClient)
      val fakeProcess = FakeProcess(alive = true, input = serverToClient, output = clientToServerOut)

      val server =
        Server(
          Implementation(name = "fake-server", version = "1"),
          ServerOptions(ServerCapabilities(tools = ServerCapabilities.Tools())),
        )

      server.addTool(name = "ping", description = "returns pong") {
        CallToolResult(content = listOf(TextContent("pong")))
      }

      val serverTransport =
        StdioServerTransport(
          inputStream = clientToServer.asSource().buffered(),
          outputStream = serverToClientOut.asSink().buffered(),
        )
      val serverSession = server.createSession(serverTransport)

      val entry = mcpServerEntry(name = "fake-mcp")
      val resolution = McpServerResolution(entry, effectiveEnabled = true, overridden = false)

      try {
        val sessionSet = openMcpSessions(listOf(resolution), launcher = { fakeProcess })

        sessionSet.size shouldBe 1
        sessionSet.allAlive shouldBe true
        sessionSet.toolRegistry.getToolOrNull("fake-mcp_ping") shouldNotBe null

        sessionSet.close()
      } finally {
        serverSession.close()
      }
    }
  }
