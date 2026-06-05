package com.commonsware.knosh.functional

import ai.koog.agents.testing.tools.mockLLMAnswer
import com.commonsware.knosh.common.RuntimeContext
import com.commonsware.knosh.tools.FileInfoTool
import de.infix.testBalloon.framework.core.testSuite
import io.kotest.assertions.withClue
import io.kotest.matchers.collections.shouldContain
import kotlinx.coroutines.Dispatchers
import okio.Path.Companion.toPath

val FileInfoFunctionalTest by testSuite {
  test("agent calls file-info tool when asked for information about a file") {
    val fakeFs = newFakeFileSystem()
    val workDir = "/work".toPath()
    fakeFs.createDirectories(workDir)
    val infoFile = workDir / "info-me.txt"
    fakeFs.write(infoFile) { writeUtf8("some content") }

    val (toolCalls, response) =
      runFunctionalTest("Get information about the file at $infoFile", fakeFs) {
        val fileInfoTool = FileInfoTool(Dispatchers.IO, RuntimeContext(fileSystem = fakeFs))
        mockLLMToolCall(fileInfoTool, FileInfoTool.Args(paths = listOf(infoFile.toString()))) onRequestContains
          "info-me.txt"
        mockLLMAnswer("The file is a regular file.").asDefaultResponse
      }

    withClue(response) { toolCalls shouldContain "file-info" }
  }
}
