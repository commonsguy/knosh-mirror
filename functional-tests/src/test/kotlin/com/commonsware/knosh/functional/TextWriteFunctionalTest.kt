package com.commonsware.knosh.functional

import ai.koog.agents.testing.tools.mockLLMAnswer
import com.commonsware.knosh.common.RuntimeContext
import com.commonsware.knosh.tools.TextWriteTool
import de.infix.testBalloon.framework.core.testSuite
import io.kotest.assertions.assertSoftly
import io.kotest.assertions.withClue
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import kotlinx.coroutines.Dispatchers
import okio.Path.Companion.toPath

val TextWriteFunctionalTest by testSuite {
  test("agent calls text-write tool and creates the file with the requested content") {
    val fakeFs = newFakeFileSystem()
    val workDir = "/work".toPath()
    fakeFs.createDirectories(workDir)
    val targetFile = workDir / "result.txt"

    val (toolCalls, response) =
      runFunctionalTest(
        "Please use the text-write tool to write a file. The file path is $targetFile and " +
          "the content should be 'Hello, Knosh!'",
        fakeFs,
      ) {
        val writeTool = TextWriteTool(Dispatchers.IO, RuntimeContext(fileSystem = fakeFs))
        mockLLMToolCall(
          writeTool,
          TextWriteTool.Args(content = "Hello, Knosh!", filePath = targetFile.toString()),
        ) onRequestContains "Hello, Knosh!"
        mockLLMAnswer("Wrote the file.").asDefaultResponse
      }

    withClue(response) {
      assertSoftly {
        toolCalls shouldContain "text-write"
        fakeFs.exists(targetFile) shouldBe true
        fakeFs.read(targetFile) { readUtf8() } shouldContain "Hello, Knosh!"
      }
    }
  }
}
