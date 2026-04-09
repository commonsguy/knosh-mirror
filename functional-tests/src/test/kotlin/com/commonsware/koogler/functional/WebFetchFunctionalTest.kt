package com.commonsware.koogler.functional

import de.infix.testBalloon.framework.core.testSuite
import io.kotest.assertions.withClue
import io.kotest.matchers.collections.shouldContain

val WebFetchFunctionalTest by testSuite {
  test("agent calls web-fetch tool when asked to retrieve a URL") {
    val (toolCalls, response) = runFunctionalTest("Fetch the content of https://commonsware.com/robots.txt")

    withClue(response) { toolCalls shouldContain "web-fetch" }
  }
}
