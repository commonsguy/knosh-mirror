package com.commonsware.koogler.functional

import de.infix.testBalloon.framework.core.testSuite
import io.kotest.assertions.assertSoftly
import io.kotest.assertions.withClue
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.shouldBe
import kotlin.io.path.exists
import kotlin.io.path.isDirectory

val CreateDirectoryFunctionalTest by testSuite {
  test("agent calls create-directory tool and creates the directory") {
    val parentDir = createWorkDir("koogler-functional-work")
    try {
      val targetDir = parentDir.resolve("new-directory")

      val (toolCalls, response) =
        runFunctionalTest(
          "Please use the create-directory tool to create a new directory. The path is ${targetDir.toAbsolutePath()}",
        )

      withClue(response) {
        assertSoftly {
          targetDir.exists() shouldBe true
          targetDir.isDirectory() shouldBe true
          toolCalls shouldContain "create-directory"
        }
      }
    } finally {
      parentDir.toFile().deleteRecursively()
    }
  }
}
