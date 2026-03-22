package com.commonsware.koogler.tools

import de.infix.testBalloon.framework.core.testSuite
import io.kotest.matchers.shouldBe

val PromptBuilderTest by testSuite {
  test("build returns empty string when no lines added") { PromptBuilder().build() shouldBe "" }

  test("build produces single line with no newlines") { PromptBuilder().appendLine("hello").build() shouldBe "hello" }

  test("build joins multiple lines with newlines") {
    val result = PromptBuilder().appendLine("line 1").appendLine("line 2").appendLine("line 3").build()

    result shouldBe "line 1\nline 2\nline 3"
  }

  test("appendLine returns the same builder instance for chaining") {
    val builder = PromptBuilder()
    val returned = builder.appendLine("text")

    returned shouldBe builder
  }
}
