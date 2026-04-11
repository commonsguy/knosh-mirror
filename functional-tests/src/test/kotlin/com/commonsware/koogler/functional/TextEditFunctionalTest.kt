package com.commonsware.koogler.functional

import de.infix.testBalloon.framework.core.testSuite
import io.kotest.assertions.assertSoftly
import io.kotest.assertions.withClue
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.string.shouldContain
import kotlin.io.path.readText
import kotlin.io.path.writeText

val TextEditFunctionalTest by testSuite {
  test("agent calls text-edit tool and modifies the file") {
    val workDir = createWorkDir("koogler-functional-work")
    try {
      val testFile = workDir.resolve("edit-me.txt")

      testFile.writeText("Hello, World!")

      val (toolCalls, response) =
        runFunctionalTest(
          "Please use the text-edit tool. The file path is ${testFile.toAbsolutePath()}. Replace the old " +
            "string 'Hello, World!' with the new string 'Hello, Koogler!'",
        )

      withClue(response) {
        assertSoftly {
          testFile.readText() shouldContain "Koogler"
          toolCalls shouldContain "text-edit"
        }
      }
    } finally {
      workDir.toFile().deleteRecursively()
    }
  }
}
