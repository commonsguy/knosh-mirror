package com.commonsware.knosh.agents

import ai.koog.agents.core.tools.ToolRegistry
import de.infix.testBalloon.framework.core.testSuite
import io.kotest.matchers.shouldBe

val McpSessionTest by testSuite {
  test("isAlive reflects the underlying process") {
    val process = FakeProcess(alive = true)
    val session = McpSession("test-server", process, fakeMcpClient(), ToolRegistry.EMPTY)

    session.isAlive shouldBe true
  }

  test("close destroys a live process") {
    val process = FakeProcess(alive = true)
    val session = McpSession("test-server", process, fakeMcpClient(), ToolRegistry.EMPTY)

    session.close()

    process.destroyCount shouldBe 1
    session.isAlive shouldBe false
  }

  test("close is a no-op on the process when it is already not alive") {
    val process = FakeProcess(alive = false)
    val session = McpSession("test-server", process, fakeMcpClient(), ToolRegistry.EMPTY)

    session.close()

    process.destroyCount shouldBe 0
  }

  test("close still destroys the process when the client fails to close cleanly") {
    val process = FakeProcess(alive = true)
    val session =
      McpSession(
        "test-server",
        process,
        fakeMcpClient(),
        ToolRegistry.EMPTY,
        closeClient = { throw IllegalStateException("client close failed") },
      )

    session.close()

    process.destroyCount shouldBe 1
  }
}
