package com.commonsware.knosh.functional

import ai.koog.agents.testing.tools.mockLLMAnswer
import com.commonsware.knosh.common.RuntimeContext
import com.commonsware.knosh.tools.MoveContentTool
import de.infix.testBalloon.framework.core.testSuite
import io.kotest.assertions.assertSoftly
import io.kotest.assertions.withClue
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.Dispatchers
import okio.Path.Companion.toPath

val MoveContentFunctionalTest by testSuite {
  test("agent calls move-content tool and moves the file") {
    val fakeFs = newFakeFileSystem()
    val workDir = "/work".toPath()
    fakeFs.createDirectories(workDir)
    val sourceFile = workDir / "source.txt"
    val destFile = workDir / "destination.txt"
    fakeFs.write(sourceFile) { writeUtf8("moved content") }

    val (toolCalls, response) =
      runFunctionalTest(
        "Please use the move-content tool. The source path is $sourceFile and the destination path is $destFile",
        fakeFs,
      ) {
        val moveTool = MoveContentTool(Dispatchers.IO, RuntimeContext(fileSystem = fakeFs))
        mockLLMToolCall(
          moveTool,
          MoveContentTool.Args(sourcePath = sourceFile.toString(), destinationPath = destFile.toString()),
        ) onRequestContains "source.txt"
        mockLLMAnswer("Moved the file.").asDefaultResponse
      }

    withClue(response) {
      assertSoftly {
        toolCalls shouldContain "move-content"
        fakeFs.exists(sourceFile) shouldBe false
        fakeFs.exists(destFile) shouldBe true
      }
    }
  }
}
