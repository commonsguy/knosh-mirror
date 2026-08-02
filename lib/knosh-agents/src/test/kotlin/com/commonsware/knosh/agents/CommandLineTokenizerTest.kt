package com.commonsware.knosh.agents

import de.infix.testBalloon.framework.core.testSuite
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe

val CommandLineTokenizerTest by testSuite {
  test("plain whitespace-separated tokens split into a list") {
    tokenizeCommandLine("bun x my-mcp") shouldBe listOf("bun", "x", "my-mcp")
  }

  test("double-quoted token with spaces is grouped into one token") {
    tokenizeCommandLine("""bun x my-mcp "/a b/c"""") shouldBe listOf("bun", "x", "my-mcp", "/a b/c")
  }

  test("single-quoted token with spaces is grouped into one token") {
    tokenizeCommandLine("bun x my-mcp '/a b/c'") shouldBe listOf("bun", "x", "my-mcp", "/a b/c")
  }

  test("backslash escapes a quote in an unquoted region") {
    tokenizeCommandLine("""foo \"bar""") shouldBe listOf("foo", "\"bar")
  }

  test("backslash is literal inside single quotes") {
    tokenizeCommandLine("""'foo\bar'""") shouldBe listOf("""foo\bar""")
  }

  test("backslash escapes a quote inside a double-quoted region") {
    tokenizeCommandLine(""""foo\"bar"""") shouldBe listOf("""foo"bar""")
  }

  test("trailing backslash with nothing to escape is treated as a literal character") {
    tokenizeCommandLine("foo\\") shouldBe listOf("foo\\")
  }

  test("runs of whitespace collapse without producing empty tokens") {
    tokenizeCommandLine("  foo    bar  ") shouldBe listOf("foo", "bar")
  }

  test("empty input tokenizes to an empty list") { tokenizeCommandLine("") shouldBe emptyList() }

  test("blank input tokenizes to an empty list") { tokenizeCommandLine("   ") shouldBe emptyList() }

  test("unterminated double quote throws IllegalArgumentException") {
    shouldThrow<IllegalArgumentException> { tokenizeCommandLine("""foo "bar""") }
  }

  test("unterminated single quote throws IllegalArgumentException") {
    shouldThrow<IllegalArgumentException> { tokenizeCommandLine("foo 'bar") }
  }
}
