package com.commonsware.knosh.functional

import ai.koog.agents.testing.tools.mockLLMAnswer
import com.commonsware.knosh.common.RuntimeContext
import com.commonsware.knosh.tools.DeleteFileTool
import de.infix.testBalloon.framework.core.testSuite
import io.kotest.assertions.assertSoftly
import io.kotest.assertions.withClue
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.Dispatchers
import okio.Path.Companion.toPath

val DeleteFileFunctionalTest by testSuite {
  test("agent calls delete-file tool and removes the file") {
    val fakeFs = newFakeFileSystem()
    val workDir = "/work".toPath()
    fakeFs.createDirectories(workDir)
    val deleteFile = workDir / "to-delete.txt"
    fakeFs.write(deleteFile) { writeUtf8("delete me") }

    val (toolCalls, response) =
      runFunctionalTest("Please use the delete-file tool. Delete the file located at $deleteFile", fakeFs) {
        val delTool = DeleteFileTool(Dispatchers.IO, RuntimeContext(fileSystem = fakeFs))
        mockLLMToolCall(delTool, DeleteFileTool.Args(paths = listOf(deleteFile.toString()))) onRequestContains "delete"
        mockLLMAnswer("Deleted the file.").asDefaultResponse
      }

    withClue(response) {
      assertSoftly {
        toolCalls shouldContain "delete-file"
        fakeFs.exists(deleteFile) shouldBe false
      }
    }
  }
}
