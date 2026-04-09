package com.commonsware.koogler.functional

import de.infix.testBalloon.framework.core.testSuite
import io.kotest.assertions.withClue
import io.kotest.matchers.collections.shouldContain
import kotlin.io.path.writeText

val GlobFunctionalTest by testSuite {
  test("agent calls glob tool when asked to find files matching a pattern") {
    val workDir = createWorkDir("koogler-functional-work")
    try {
      workDir.resolve("alpha.txt").writeText("alpha")
      workDir.resolve("beta.txt").writeText("beta")
      workDir.resolve("gamma.kt").writeText("gamma")

      val (toolCalls, response) =
        runFunctionalTest("Find all .txt files in the directory ${workDir.toAbsolutePath()} using a glob pattern")

      withClue(response) { toolCalls shouldContain "glob" }
    } finally {
      workDir.toFile().deleteRecursively()
    }
  }
}
