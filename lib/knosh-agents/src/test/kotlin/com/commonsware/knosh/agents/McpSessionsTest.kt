package com.commonsware.knosh.agents

import ai.koog.agents.core.tools.ToolRegistry
import de.infix.testBalloon.framework.core.testSuite
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain

private fun registryOf(vararg names: String) = ToolRegistry { tools(names.map { StubMcpTool(it) }) }

val McpSessionsTest by testSuite {
  test("close terminates every session even when one of them throws while closing") {
    val throwing = FakeProcess(alive = true, onDestroy = { throw IllegalStateException("destroy failed") })
    val healthy = FakeProcess(alive = true)
    val set =
      McpSessions(
        listOf(
          LocalMcpSession("throwing", throwing, fakeMcpClient(), ToolRegistry.EMPTY),
          LocalMcpSession("healthy", healthy, fakeMcpClient(), ToolRegistry.EMPTY),
        )
      )

    set.close()

    healthy.destroyCount shouldBe 1
  }

  test("size reflects the number of sessions") {
    val set = McpSessions(listOf(LocalMcpSession("a", FakeProcess(), fakeMcpClient(), ToolRegistry.EMPTY)))

    set.size shouldBe 1
  }

  test("allAlive is true only when every session is alive") {
    val set =
      McpSessions(
        listOf(
          LocalMcpSession("alive", FakeProcess(alive = true), fakeMcpClient(), ToolRegistry.EMPTY),
          LocalMcpSession("dead", FakeProcess(alive = false), fakeMcpClient(), ToolRegistry.EMPTY),
        )
      )

    set.allAlive shouldBe false
  }

  test("allAlive is true when every session is alive") {
    val set =
      McpSessions(listOf(LocalMcpSession("alive", FakeProcess(alive = true), fakeMcpClient(), ToolRegistry.EMPTY)))

    set.allAlive shouldBe true
  }

  test("close on an empty set does nothing and does not throw") {
    val set = McpSessions(emptyList())

    set.close()

    set.size shouldBe 0
  }

  test("toolRegistry merges every session's tools") {
    val set =
      McpSessions(
        listOf(
          LocalMcpSession("a", FakeProcess(), fakeMcpClient(), registryOf("one")),
          LocalMcpSession("b", FakeProcess(), fakeMcpClient(), registryOf("two")),
        )
      )

    set.toolRegistry.getToolOrNull("one") shouldBe set.toolRegistry.tools.first { it.name == "one" }
    set.toolRegistry.getToolOrNull("two") shouldBe set.toolRegistry.tools.first { it.name == "two" }
    set.toolRegistry.tools.size shouldBe 2
  }

  test("a tool name colliding with knownToolNames is dropped with a warning naming the tool and the server") {
    lateinit var set: McpSessions
    val stderr = captureStderr {
      set =
        McpSessions(
          listOf(LocalMcpSession("mine", FakeProcess(), fakeMcpClient(), registryOf("built-in"))),
          knownToolNames = setOf("built-in"),
        )
    }

    set.toolRegistry.tools.size shouldBe 0
    stderr shouldContain "Warning"
    stderr shouldContain "built-in"
    stderr shouldContain "mine"
  }

  test("a tool name colliding with an earlier session's tool is dropped, first session wins") {
    val set =
      McpSessions(
        listOf(
          LocalMcpSession("first", FakeProcess(), fakeMcpClient(), registryOf("shared")),
          LocalMcpSession("second", FakeProcess(), fakeMcpClient(), registryOf("shared")),
        )
      )

    set.toolRegistry.tools.size shouldBe 1
  }
}
