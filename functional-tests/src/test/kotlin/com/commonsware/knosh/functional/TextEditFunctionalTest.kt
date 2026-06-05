package com.commonsware.knosh.functional

import ai.koog.agents.testing.tools.mockLLMAnswer
import com.commonsware.knosh.common.RuntimeContext
import com.commonsware.knosh.tools.TextEditTool
import de.infix.testBalloon.framework.core.testSuite
import io.kotest.assertions.assertSoftly
import io.kotest.assertions.withClue
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.string.shouldContain
import kotlinx.coroutines.Dispatchers
import okio.Path.Companion.toPath

val TextEditFunctionalTest by testSuite {
  test("agent calls text-edit tool and modifies the file") {
    val fakeFs = newFakeFileSystem()
    val workDir = "/work".toPath()
    fakeFs.createDirectories(workDir)
    val editFile = workDir / "edit-me.txt"
    fakeFs.write(editFile) { writeUtf8("Hello, World!") }

    val (toolCalls, response) =
      runFunctionalTest(
        "Please use the text-edit tool. The file path is $editFile. Replace 'Hello, World!' with 'Hello, Knosh!'",
        fakeFs,
      ) {
        val editTool = TextEditTool(Dispatchers.IO, RuntimeContext(fileSystem = fakeFs))
        mockLLMToolCall(
          editTool,
          TextEditTool.Args(filePath = editFile.toString(), oldString = "Hello, World!", newString = "Hello, Knosh!"),
        ) onRequestContains "Hello, World!"
        mockLLMAnswer("Edited the file.").asDefaultResponse
      }

    withClue(response) {
      assertSoftly {
        toolCalls shouldContain "text-edit"
        fakeFs.read(editFile) { readUtf8() } shouldContain "Knosh"
      }
    }
  }
}
