package com.commonsware.koogler.functional

import de.infix.testBalloon.framework.core.testSuite
import io.kotest.assertions.assertSoftly
import io.kotest.assertions.withClue
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.shouldBe
import kotlin.io.path.exists
import kotlin.io.path.writeText

val DeleteFileFunctionalTest by testSuite {
  test("agent calls delete-file tool and removes the file") {
    val workDir = createWorkDir("koogler-functional-work")
    try {
      val testFile = workDir.resolve("to-delete.txt")

      testFile.writeText("delete me")

      val (toolCalls, response) =
        runFunctionalTest("Please use the delete-file tool. Delete the file located at ${testFile.toAbsolutePath()}")

      withClue(response) {
        assertSoftly {
          testFile.exists() shouldBe false
          toolCalls shouldContain "delete-file"
        }
      }
    } finally {
      workDir.toFile().deleteRecursively()
    }
  }
}
