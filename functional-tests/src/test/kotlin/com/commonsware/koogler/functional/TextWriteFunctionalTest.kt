package com.commonsware.koogler.functional

import de.infix.testBalloon.framework.core.testSuite
import io.kotest.assertions.assertSoftly
import io.kotest.assertions.withClue
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import kotlin.io.path.exists
import kotlin.io.path.readText

val TextWriteFunctionalTest by testSuite {
  test("agent calls text-write tool and creates the file with the requested content") {
    val workDir = createWorkDir("koogler-functional-work")
    try {
      val targetFile = workDir.resolve("result.txt")

      val (toolCalls, response) =
        runFunctionalTest(
          "Please use the text-write tool to write a file. The file path is ${targetFile.toAbsolutePath()} and " +
            "the content should be 'Hello, Koogler!'",
        )

      withClue(response) {
        assertSoftly {
          targetFile.exists() shouldBe true
          targetFile.readText() shouldContain "Hello, Koogler!"
          toolCalls shouldContain "text-write"
        }
      }
    } finally {
      workDir.toFile().deleteRecursively()
    }
  }
}
