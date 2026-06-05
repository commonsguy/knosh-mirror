package com.commonsware.knosh.functional

import ai.koog.agents.testing.tools.mockLLMAnswer
import com.commonsware.knosh.tools.TextReadTool
import de.infix.testBalloon.framework.core.testSuite
import io.kotest.assertions.withClue
import io.kotest.matchers.collections.shouldContain
import kotlinx.coroutines.Dispatchers
import okio.Path.Companion.toPath

val TextReadFunctionalTest by testSuite {
  test("agent calls text-read tool when asked to read a file") {
    val fakeFs = newFakeFileSystem()
    val workDir = "/work".toPath()

    fakeFs.createDirectories(workDir)
    val secretFile = workDir / "secret.txt"
    fakeFs.write(secretFile) { writeUtf8("The secret word is: KNOSH") }

    val (toolCalls, response) =
      runFunctionalTest("Read the file at $secretFile and tell me the secret word.", fakeFs) {
        val textReadTool =
          TextReadTool(Dispatchers.IO, com.commonsware.knosh.common.RuntimeContext(fileSystem = fakeFs))
        mockLLMToolCall(textReadTool, TextReadTool.Args(filePath = secretFile.toString(), offset = 1)) onRequestContains
          "secret.txt"
        mockLLMAnswer("The secret word is KNOSH.") onRequestContains "KNOSH"
        mockLLMAnswer("Done.").asDefaultResponse
      }

    withClue(response) { toolCalls shouldContain "text-read" }
  }
}
