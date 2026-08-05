package com.commonsware.knosh.functional

import ai.koog.agents.core.tools.Tool
import ai.koog.agents.testing.tools.mockLLMAnswer
import ai.koog.agents.testing.tools.mockLLMToolCall
import ai.koog.serialization.JSONObject
import ai.koog.serialization.kotlinx.toKoogJSONObject
import com.commonsware.knosh.agents.defaultGlobalConfigFile
import com.commonsware.knosh.common.RuntimeContext
import de.infix.testBalloon.framework.core.TestCompartment
import de.infix.testBalloon.framework.core.testSuite
import io.kotest.assertions.withClue
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.shouldBe
import java.io.File
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** Whether an executable named `ksrc` is present on `PATH`. */
private fun ksrcOnPath(): Boolean =
  System.getenv("PATH").orEmpty().split(File.pathSeparatorChar).any { dir ->
    File(dir, "ksrc").let { it.isFile && it.canExecute() }
  }

// Spawning a real ksrc process and waiting on its real handshake needs a real-time dispatcher: the default
// virtual-time test scope auto-advances past `withTimeout` while blocked on real process I/O.
val McpToolDiscoveryFunctionalTest by
  testSuite(compartment = { TestCompartment.RealTime }) {
    test("a real ksrc mcp server's tools are offered under namespaced names and are executable by the model") {
      check(ksrcOnPath()) { "ksrc is not on PATH. Install ksrc (see the ksrc plugin skill) before running this test." }

      val fakeFs = newFakeFileSystem()
      val context = RuntimeContext(fileSystem = fakeFs)
      val configFile = defaultGlobalConfigFile(context)

      fakeFs.createDirectories(configFile.parent!!)
      fakeFs.write(configFile) { writeUtf8("""{"mcp": {"ksrc-mcp": {"command": ["ksrc", "mcp"]}}}""") }

      val bogusFileId = "bogus:bogus:1!/bogus.kt"
      val promptText = "Look up the source file with id $bogusFileId using the cat tool"

      val result =
        runFunctionalTest(promptText, fakeFs) { toolRegistry ->
          @Suppress("UNCHECKED_CAST") val catTool = toolRegistry.getTool("ksrc-mcp_cat") as Tool<JSONObject, *>
          val catArgs = buildJsonObject { put("fileId", bogusFileId) }.toKoogJSONObject()

          // onRequestEquals, not onRequestContains: the real tool result text also contains "bogus" (as part of a
          // suggested `ksrc fetch` command), so a substring match would re-trigger the tool call forever.
          mockLLMToolCall(catTool, catArgs) onRequestEquals promptText
          mockLLMAnswer("Done.").asDefaultResponse
        }

      withClue(result.response) {
        result.offeredToolNames shouldContain "ksrc-mcp_search"
        result.offeredToolNames shouldContain "ksrc-mcp_cat"
        result.offeredToolNames shouldContain "ksrc-mcp_deps"
        result.toolResultContents.any { "E_NO_SOURCES" in it } shouldBe true
      }
    }
  }
