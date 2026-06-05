package com.commonsware.knosh.functional

import ai.koog.agents.testing.tools.mockLLMAnswer
import com.commonsware.knosh.common.RuntimeContext
import com.commonsware.knosh.tools.GrepTool
import de.infix.testBalloon.framework.core.testSuite
import io.kotest.assertions.withClue
import io.kotest.matchers.collections.shouldContain
import kotlinx.coroutines.Dispatchers
import okio.Path.Companion.toPath

val GrepFunctionalTest by testSuite {
  test("agent calls grep tool when asked to search for text in files") {
    val fakeFs = newFakeFileSystem()
    val workDir = "/work".toPath()
    fakeFs.createDirectories(workDir)
    fakeFs.write(workDir / "haystack.txt") { writeUtf8("Looking for SEARCHME in this file") }

    val (toolCalls, response) =
      runFunctionalTest("Search for the text 'SEARCHME' in the directory $workDir", fakeFs) {
        val grepTool = GrepTool(Dispatchers.IO, RuntimeContext(fileSystem = fakeFs))
        mockLLMToolCall(grepTool, GrepTool.Args(pattern = "SEARCHME", path = workDir.toString())) onRequestContains
          "SEARCHME"
        mockLLMAnswer("Found SEARCHME in haystack.txt.").asDefaultResponse
      }

    withClue(response) { toolCalls shouldContain "grep" }
  }
}
