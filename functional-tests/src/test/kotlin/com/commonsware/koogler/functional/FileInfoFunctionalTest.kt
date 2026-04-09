package com.commonsware.koogler.functional

import de.infix.testBalloon.framework.core.testSuite
import io.kotest.assertions.withClue
import io.kotest.matchers.collections.shouldContain
import kotlin.io.path.writeText

val FileInfoFunctionalTest by testSuite {
  test("agent calls file-info tool when asked for information about a file") {
    val workDir = createWorkDir("koogler-functional-work")
    try {
      val testFile = workDir.resolve("info-me.txt")

      testFile.writeText("some content")

      val (toolCalls, response) = runFunctionalTest("Get information about the file at ${testFile.toAbsolutePath()}")

      withClue(response) { toolCalls shouldContain "file-info" }
    } finally {
      workDir.toFile().deleteRecursively()
    }
  }
}
