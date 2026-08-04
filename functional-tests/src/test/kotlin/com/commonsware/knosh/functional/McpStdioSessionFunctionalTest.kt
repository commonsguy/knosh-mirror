package com.commonsware.knosh.functional

import com.commonsware.knosh.agents.AIAgentFactory
import com.commonsware.knosh.agents.defaultGlobalConfigFile
import com.commonsware.knosh.common.RuntimeContext
import de.infix.testBalloon.framework.core.TestCompartment
import de.infix.testBalloon.framework.core.testSuite
import io.kotest.matchers.shouldBe
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel

/** Whether an executable named `ksrc` is present on `PATH`. */
private fun ksrcOnPath(): Boolean =
  System.getenv("PATH").orEmpty().split(File.pathSeparatorChar).any { dir ->
    File(dir, "ksrc").let { it.isFile && it.canExecute() }
  }

// Spawning a real ksrc process and waiting on its real handshake needs a real-time dispatcher: the default
// virtual-time test scope auto-advances past `withTimeout` while blocked on real process I/O.
val McpStdioSessionFunctionalTest by
  testSuite(compartment = { TestCompartment.RealTime }) {
    test("opening and closing the session set starts and stops a real ksrc mcp process") {
      check(ksrcOnPath()) { "ksrc is not on PATH. Install ksrc (see the ksrc plugin skill) before running this test." }

      val fakeFs = newFakeFileSystem()
      val context = RuntimeContext(fileSystem = fakeFs)
      val configFile = defaultGlobalConfigFile(context)

      fakeFs.createDirectories(configFile.parent!!)
      fakeFs.write(configFile) { writeUtf8("""{"mcp": {"ksrc-mcp": {"command": ["ksrc", "mcp"]}}}""") }

      val scope = CoroutineScope(SupervisorJob())
      val factory = AIAgentFactory(scope, context = context)

      try {
        val sessions = factory.openMcpSessions()

        sessions.size shouldBe 1
        sessions.allAlive shouldBe true

        sessions.close()

        sessions.allAlive shouldBe false
      } finally {
        factory.close()
        scope.cancel()
      }
    }
  }
