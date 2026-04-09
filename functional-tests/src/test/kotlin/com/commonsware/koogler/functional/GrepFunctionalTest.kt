package com.commonsware.koogler.functional

import de.infix.testBalloon.framework.core.testSuite
import io.kotest.assertions.withClue
import io.kotest.matchers.collections.shouldContain
import kotlin.io.path.writeText

val GrepFunctionalTest by testSuite {
  test("agent calls grep tool when asked to search for text in files") {
    val workDir = createWorkDir("koogler-functional-work")
    try {
      workDir.resolve("haystack.txt").writeText("Looking for SEARCHME in this file")

      val (toolCalls, response) =
        runFunctionalTest("Search for the text 'SEARCHME' in the directory ${workDir.toAbsolutePath()}")

      withClue(response) { toolCalls shouldContain "grep" }
    } finally {
      workDir.toFile().deleteRecursively()
    }
  }
}
