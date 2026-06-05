package com.commonsware.knosh.functional

import ai.koog.agents.testing.tools.mockLLMAnswer
import com.commonsware.knosh.common.RuntimeContext
import com.commonsware.knosh.tools.CreateDirectoryTool
import de.infix.testBalloon.framework.core.testSuite
import io.kotest.assertions.assertSoftly
import io.kotest.assertions.withClue
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.Dispatchers
import okio.Path.Companion.toPath

val CreateDirectoryFunctionalTest by testSuite {
  test("agent calls create-directory tool and creates the directory") {
    val fakeFs = newFakeFileSystem()
    val workDir = "/work".toPath()
    fakeFs.createDirectories(workDir)
    val newDir = workDir / "new-directory"

    val (toolCalls, response) =
      runFunctionalTest("Please use the create-directory tool to create a new directory. The path is $newDir", fakeFs) {
        val createTool = CreateDirectoryTool(Dispatchers.IO, RuntimeContext(fileSystem = fakeFs))
        mockLLMToolCall(createTool, CreateDirectoryTool.Args(paths = listOf(newDir.toString()))) onRequestContains
          "new-directory"
        mockLLMAnswer("Created the directory.").asDefaultResponse
      }

    withClue(response) {
      assertSoftly {
        toolCalls shouldContain "create-directory"
        fakeFs.exists(newDir) shouldBe true
        fakeFs.metadataOrNull(newDir)?.isDirectory shouldBe true
      }
    }
  }
}
