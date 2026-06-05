package com.commonsware.knosh.functional

import ai.koog.agents.testing.tools.mockLLMAnswer
import com.commonsware.knosh.common.RuntimeContext
import com.commonsware.knosh.tools.ListDirectoryTreeTool
import de.infix.testBalloon.framework.core.testSuite
import io.kotest.assertions.withClue
import io.kotest.matchers.collections.shouldContain
import kotlinx.coroutines.Dispatchers
import okio.Path.Companion.toPath

val ListDirectoryTreeFunctionalTest by testSuite {
  test("agent calls list-directory-tree tool when asked to list a directory tree") {
    val fakeFs = newFakeFileSystem()
    val workDir = "/work".toPath()
    fakeFs.createDirectories(workDir)
    fakeFs.write(workDir / "file1.txt") { writeUtf8("one") }
    fakeFs.write(workDir / "file2.txt") { writeUtf8("two") }

    val (toolCalls, response) =
      runFunctionalTest("List the directory tree of $workDir", fakeFs) {
        val ldtTool = ListDirectoryTreeTool(Dispatchers.IO, RuntimeContext(fileSystem = fakeFs))
        mockLLMToolCall(ldtTool, ListDirectoryTreeTool.Args(path = workDir.toString())) onRequestContains
          "directory tree"
        mockLLMAnswer("The directory contains file1.txt and file2.txt.").asDefaultResponse
      }

    withClue(response) { toolCalls shouldContain "list-directory-tree" }
  }
}
