package com.commonsware.koogler.functional

import de.infix.testBalloon.framework.core.testSuite
import io.kotest.assertions.withClue
import io.kotest.matchers.collections.shouldContain
import kotlin.io.path.writeText

val ListDirectoryTreeFunctionalTest by testSuite {
  test("agent calls list-directory-tree tool when asked to list a directory tree") {
    val workDir = createWorkDir("koogler-functional-work")
    try {
      workDir.resolve("file1.txt").writeText("one")
      workDir.resolve("file2.txt").writeText("two")

      val (toolCalls, response) = runFunctionalTest("List the directory tree of ${workDir.toAbsolutePath()}")

      withClue(response) { toolCalls shouldContain "list-directory-tree" }
    } finally {
      workDir.toFile().deleteRecursively()
    }
  }
}
