package com.commonsware.koogler.functional

import de.infix.testBalloon.framework.core.testSuite
import io.kotest.assertions.assertSoftly
import io.kotest.assertions.withClue
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.shouldBe
import kotlin.io.path.exists
import kotlin.io.path.writeText

val MoveContentFunctionalTest by testSuite {
  test("agent calls move-content tool and moves the file") {
    val workDir = createWorkDir("koogler-functional-work")
    try {
      val sourceFile = workDir.resolve("source.txt")
      val destFile = workDir.resolve("destination.txt")

      sourceFile.writeText("moved content")

      val (toolCalls, response) =
        runFunctionalTest(
          "Please use the move-content tool. The source path is ${sourceFile.toAbsolutePath()} and the " +
            "destination path is ${destFile.toAbsolutePath()}",
        )

      withClue(response) {
        assertSoftly {
          sourceFile.exists() shouldBe false
          destFile.exists() shouldBe true
          toolCalls shouldContain "move-content"
        }
      }
    } finally {
      workDir.toFile().deleteRecursively()
    }
  }
}
