package com.commonsware.knosh.functional

import ai.koog.agents.testing.tools.mockLLMAnswer
import com.commonsware.knosh.common.RuntimeContext
import com.commonsware.knosh.tools.GlobTool
import de.infix.testBalloon.framework.core.testSuite
import io.kotest.assertions.withClue
import io.kotest.matchers.collections.shouldContain
import kotlinx.coroutines.Dispatchers
import okio.Path.Companion.toPath

val GlobFunctionalTest by testSuite {
  test("agent calls glob tool when asked to find files matching a pattern") {
    val fakeFs = newFakeFileSystem()
    val workDir = "/work".toPath()
    fakeFs.createDirectories(workDir)
    fakeFs.write(workDir / "alpha.txt") { writeUtf8("alpha") }
    fakeFs.write(workDir / "beta.txt") { writeUtf8("beta") }
    fakeFs.write(workDir / "gamma.kt") { writeUtf8("gamma") }

    val (toolCalls, response) =
      runFunctionalTest("Find all .txt files in $workDir using a glob pattern", fakeFs) {
        val globTool = GlobTool(Dispatchers.IO, RuntimeContext(fileSystem = fakeFs))
        mockLLMToolCall(globTool, GlobTool.Args(pattern = "*.txt", path = workDir.toString())) onRequestContains ".txt"
        mockLLMAnswer("Found alpha.txt and beta.txt.").asDefaultResponse
      }

    withClue(response) { toolCalls shouldContain "glob" }
  }
}
