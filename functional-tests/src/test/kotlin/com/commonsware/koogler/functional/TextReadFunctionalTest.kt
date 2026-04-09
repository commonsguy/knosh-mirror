package com.commonsware.koogler.functional

import de.infix.testBalloon.framework.core.testSuite
import io.kotest.assertions.withClue
import io.kotest.matchers.collections.shouldContain
import kotlin.io.path.writeText

val TextReadFunctionalTest by testSuite {
  test("agent calls text-read tool when asked to read a file") {
    val workDir = createWorkDir("koogler-functional-work")
    try {
      val testFile = workDir.resolve("secret.txt")

      testFile.writeText("The secret word is: KOOGLER")

      val (toolCalls, response) =
        runFunctionalTest("Read the file at ${testFile.toAbsolutePath()} and tell me the secret word.")

      withClue(response) { toolCalls shouldContain "text-read" }
    } finally {
      workDir.toFile().deleteRecursively()
    }
  }
}
