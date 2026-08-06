package com.commonsware.knosh.agents

import ai.koog.agents.core.tools.ToolRegistry
import de.infix.testBalloon.framework.core.testSuite
import io.kotest.matchers.shouldBe
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.job

val McpSessionTest by testSuite {
  test("isAlive reflects the underlying process") {
    val process = FakeProcess(alive = true)
    val session = LocalMcpSession("test-server", process, fakeMcpClient(), ToolRegistry.EMPTY)

    session.isAlive shouldBe true
  }

  test("close destroys a live process") {
    val process = FakeProcess(alive = true)
    val session = LocalMcpSession("test-server", process, fakeMcpClient(), ToolRegistry.EMPTY)

    session.close()

    process.destroyCount shouldBe 1
    session.isAlive shouldBe false
  }

  test("close is a no-op on the process when it is already not alive") {
    val process = FakeProcess(alive = false)
    val session = LocalMcpSession("test-server", process, fakeMcpClient(), ToolRegistry.EMPTY)

    session.close()

    process.destroyCount shouldBe 0
  }

  test("close still destroys the process when the client fails to close cleanly") {
    val process = FakeProcess(alive = true)
    val session =
      LocalMcpSession(
        "test-server",
        process,
        fakeMcpClient(),
        ToolRegistry.EMPTY,
        closeClient = { throw IllegalStateException("client close failed") },
      )

    session.close()

    process.destroyCount shouldBe 1
  }

  test("RemoteMcpSession isAlive is true before close and false after") {
    val httpClient = HttpClient(MockEngine { respond("", HttpStatusCode.OK) })
    val session = RemoteMcpSession("test-remote", httpClient, fakeMcpClient(), ToolRegistry.EMPTY)

    session.isAlive shouldBe true

    session.close()

    session.isAlive shouldBe false
  }

  test("RemoteMcpSession close closes its HttpClient") {
    val httpClient = HttpClient(MockEngine { respond("", HttpStatusCode.OK) })
    val session = RemoteMcpSession("test-remote", httpClient, fakeMcpClient(), ToolRegistry.EMPTY)

    session.close()

    httpClient.coroutineContext.job.isActive shouldBe false
  }

  test("RemoteMcpSession close still closes the HttpClient when the client fails to close cleanly") {
    val httpClient = HttpClient(MockEngine { respond("", HttpStatusCode.OK) })
    val session =
      RemoteMcpSession(
        "test-remote",
        httpClient,
        fakeMcpClient(),
        ToolRegistry.EMPTY,
        closeClient = { throw IllegalStateException("client close failed") },
      )

    session.close()

    httpClient.coroutineContext.job.isActive shouldBe false
  }
}
