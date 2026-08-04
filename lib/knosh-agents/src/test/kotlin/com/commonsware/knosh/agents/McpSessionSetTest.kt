package com.commonsware.knosh.agents

import de.infix.testBalloon.framework.core.testSuite
import io.kotest.matchers.shouldBe

val McpSessionSetTest by testSuite {
  test("close terminates every session even when one of them throws while closing") {
    val throwing = FakeProcess(alive = true, onDestroy = { throw IllegalStateException("destroy failed") })
    val healthy = FakeProcess(alive = true)
    val set =
      McpSessionSet(
        listOf(McpSession("throwing", throwing, fakeMcpClient()), McpSession("healthy", healthy, fakeMcpClient()))
      )

    set.close()

    healthy.destroyCount shouldBe 1
  }

  test("size reflects the number of sessions") {
    val set = McpSessionSet(listOf(McpSession("a", FakeProcess(), fakeMcpClient())))

    set.size shouldBe 1
  }

  test("allAlive is true only when every session is alive") {
    val set =
      McpSessionSet(
        listOf(
          McpSession("alive", FakeProcess(alive = true), fakeMcpClient()),
          McpSession("dead", FakeProcess(alive = false), fakeMcpClient()),
        )
      )

    set.allAlive shouldBe false
  }

  test("allAlive is true when every session is alive") {
    val set = McpSessionSet(listOf(McpSession("alive", FakeProcess(alive = true), fakeMcpClient())))

    set.allAlive shouldBe true
  }

  test("close on an empty set does nothing and does not throw") {
    val set = McpSessionSet(emptyList())

    set.close()

    set.size shouldBe 0
  }
}
