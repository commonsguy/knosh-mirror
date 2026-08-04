package com.commonsware.knosh.agents

import de.infix.testBalloon.framework.core.testSuite
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.PrintStream
import kotlinx.coroutines.delay

private suspend fun captureStderr(block: suspend () -> Unit): String {
  val original = System.err
  val buffer = ByteArrayOutputStream()

  System.setErr(PrintStream(buffer))

  try {
    block()
  } finally {
    System.setErr(original)
  }

  return buffer.toString()
}

val McpSessionOpenerTest by testSuite {
  test("an enabled server opens a live session") {
    val entry = mcpServerEntry(name = "github")
    val resolution = McpServerResolution(entry, effectiveEnabled = true, overridden = false)

    val sessionSet =
      openMcpSessions(listOf(resolution), launcher = { FakeProcess(alive = true) }, connector = { fakeMcpClient() })

    sessionSet.size shouldBe 1
    sessionSet.allAlive shouldBe true
  }

  test("a disabled server is skipped and never launched") {
    val entry = mcpServerEntry(name = "github")
    val resolution = McpServerResolution(entry, effectiveEnabled = false, overridden = false)
    var launched = false

    val sessionSet =
      openMcpSessions(
        listOf(resolution),
        launcher = {
          launched = true
          FakeProcess()
        },
        connector = { fakeMcpClient() },
      )

    sessionSet.size shouldBe 0
    launched shouldBe false
  }

  test("a launch failure with required = false warns and is skipped while other servers still open") {
    val failing = mcpServerEntry(name = "broken", required = false)
    val healthy = mcpServerEntry(name = "github", required = false)
    val resolutions =
      listOf(
        McpServerResolution(failing, effectiveEnabled = true, overridden = false),
        McpServerResolution(healthy, effectiveEnabled = true, overridden = false),
      )

    lateinit var sessionSet: McpSessionSet
    val stderr = captureStderr {
      sessionSet =
        openMcpSessions(
          resolutions,
          launcher = { entry -> if (entry.name == "broken") throw IOException("no such command") else FakeProcess() },
          connector = { fakeMcpClient() },
        )
    }

    sessionSet.size shouldBe 1
    stderr shouldContain "Warning"
    stderr shouldContain "broken"
  }

  test("the same failure with required = true aborts and closes any already-opened sessions") {
    val healthy = mcpServerEntry(name = "github", required = false)
    val failing = mcpServerEntry(name = "broken", required = true)
    val resolutions =
      listOf(
        McpServerResolution(healthy, effectiveEnabled = true, overridden = false),
        McpServerResolution(failing, effectiveEnabled = true, overridden = false),
      )
    val healthyProcess = FakeProcess(alive = true)

    val exception =
      shouldThrow<McpServerStartupException> {
        openMcpSessions(
          resolutions,
          launcher = { entry -> if (entry.name == "broken") throw IOException("no such command") else healthyProcess },
          connector = { fakeMcpClient() },
        )
      }

    exception.message shouldContain "broken"
    healthyProcess.destroyCount shouldBe 1
  }

  test("a startup that exceeds the timeout destroys the process and follows the required = false policy") {
    val entry = mcpServerEntry(name = "slow", timeout = 1, required = false)
    val resolution = McpServerResolution(entry, effectiveEnabled = true, overridden = false)
    val process = FakeProcess(alive = true)

    lateinit var sessionSet: McpSessionSet
    val stderr = captureStderr {
      sessionSet =
        openMcpSessions(
          listOf(resolution),
          launcher = { process },
          connector = {
            delay(1500)
            fakeMcpClient()
          },
        )
    }

    sessionSet.size shouldBe 0
    process.destroyCount shouldBe 1
    stderr shouldContain "slow"
  }

  test("a startup that exceeds the timeout with required = true aborts") {
    val entry = mcpServerEntry(name = "slow", timeout = 1, required = true)
    val resolution = McpServerResolution(entry, effectiveEnabled = true, overridden = false)
    val process = FakeProcess(alive = true)

    val exception =
      shouldThrow<McpServerStartupException> {
        openMcpSessions(
          listOf(resolution),
          launcher = { process },
          connector = {
            delay(1500)
            fakeMcpClient()
          },
        )
      }

    exception.message shouldContain "slow"
    process.destroyCount shouldBe 1
  }

  test("the default launcher spawns a real process for a nonexistent command") {
    val entry = mcpServerEntry(name = "missing-binary", command = listOf("definitely-not-a-real-mcp-binary-xyz"))
    val resolution = McpServerResolution(entry, effectiveEnabled = true, overridden = false)

    lateinit var sessionSet: McpSessionSet
    val stderr = captureStderr { sessionSet = openMcpSessions(listOf(resolution), connector = { fakeMcpClient() }) }

    sessionSet.size shouldBe 0
    stderr shouldContain "missing-binary"
  }
}
