package com.commonsware.koogler.functional

import de.infix.testBalloon.framework.core.testSuite
import io.kotest.assertions.withClue
import io.kotest.matchers.collections.shouldContain

val GetWorkingDirectoryFunctionalTest by testSuite {
  test("agent calls get-working-directory tool when asked for the working directory") {
    val (toolCalls, response) = runFunctionalTest("What is the current working directory?")

    withClue(response) { toolCalls shouldContain "get-working-directory" }
  }
}
