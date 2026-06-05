package com.commonsware.knosh.functional

import ai.koog.agents.testing.tools.mockLLMAnswer
import com.commonsware.knosh.common.RuntimeContext
import com.commonsware.knosh.tools.GetWorkingDirectoryTool
import de.infix.testBalloon.framework.core.testSuite
import io.kotest.assertions.withClue
import io.kotest.matchers.collections.shouldContain
import okio.Path.Companion.toPath

val GetWorkingDirectoryFunctionalTest by testSuite {
  test("agent calls get-working-directory tool when asked for the working directory") {
    val fakeFs = newFakeFileSystem()
    fakeFs.createDirectories("/work".toPath())

    val (toolCalls, response) =
      runFunctionalTest("What is the current working directory?", fakeFs) {
        val gwdTool = GetWorkingDirectoryTool(RuntimeContext(fileSystem = fakeFs))
        mockLLMToolCall(gwdTool, GetWorkingDirectoryTool.Args()) onRequestContains "working directory"
        mockLLMAnswer("The current working directory is /work.").asDefaultResponse
      }

    withClue(response) { toolCalls shouldContain "get-working-directory" }
  }
}
