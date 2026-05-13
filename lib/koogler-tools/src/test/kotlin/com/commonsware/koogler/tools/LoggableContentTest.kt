package com.commonsware.koogler.tools

import de.infix.testBalloon.framework.core.testSuite
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain

val LoggableContentTest by testSuite {
  // TextWriteTool.Args

  test("TextWriteTool.Args logContent(truncateLongFields=false) returns full toString") {
    val args = TextWriteTool.Args(content = "hello world", filePath = "/tmp/foo.txt")

    args.logContent(truncateLongFields = false) shouldBe args.toString()
  }

  test("TextWriteTool.Args logContent(truncateLongFields=true) shows short content unchanged") {
    val args = TextWriteTool.Args(content = "hello world", filePath = "/tmp/foo.txt")
    val result = args.logContent(truncateLongFields = true)

    result shouldContain "/tmp/foo.txt"
    result shouldContain "hello world"
  }

  test("TextWriteTool.Args logContent(truncateLongFields=true) truncates long content") {
    val longContent = "a".repeat(300)
    val args = TextWriteTool.Args(content = longContent, filePath = "/tmp/foo.txt")
    val result = args.logContent(truncateLongFields = true)

    result shouldContain "/tmp/foo.txt"
    result shouldContain "a".repeat(80)
    result shouldContain "<redacted: 300 chars>"
    result shouldNotContain longContent
  }

  test("TextWriteTool.Args logContent(truncateLongFields=true) truncates content at first newline") {
    val args = TextWriteTool.Args(content = "first line\nsecond line", filePath = "/tmp/foo.txt")
    val result = args.logContent(truncateLongFields = true)

    result shouldContain "/tmp/foo.txt"
    result shouldContain "first line<redacted: 22 chars>"
    result shouldNotContain "second line"
  }

  test(
    "TextWriteTool.Args logContent(truncateLongFields=true) truncates at min(newline, prefix) when content is long and multiline"
  ) {
    val longMultiline = "a".repeat(100) + "\n" + "b".repeat(100)
    val args = TextWriteTool.Args(content = longMultiline, filePath = "/tmp/foo.txt")
    val result = args.logContent(truncateLongFields = true)

    result shouldContain "<redacted: 201 chars>"
    result shouldNotContain "b".repeat(100)
  }

  // TextEditTool.Args

  test("TextEditTool.Args logContent(truncateLongFields=false) returns full toString") {
    val args = TextEditTool.Args(filePath = "/tmp/foo.kt", oldString = "foo", newString = "bar")

    args.logContent(truncateLongFields = false) shouldBe args.toString()
  }

  test("TextEditTool.Args logContent(truncateLongFields=true) shows short oldString and newString unchanged") {
    val args =
      TextEditTool.Args(filePath = "/tmp/foo.kt", oldString = "old content here", newString = "new content here")
    val result = args.logContent(truncateLongFields = true)

    result shouldContain "/tmp/foo.kt"
    result shouldContain "old content here"
    result shouldContain "new content here"
  }

  test("TextEditTool.Args logContent(truncateLongFields=true) truncates long oldString and newString") {
    val longOld = "a".repeat(300)
    val longNew = "b".repeat(300)
    val args = TextEditTool.Args(filePath = "/tmp/foo.kt", oldString = longOld, newString = longNew)
    val result = args.logContent(truncateLongFields = true)

    result shouldContain "/tmp/foo.kt"
    result shouldContain "a".repeat(80)
    result shouldContain "b".repeat(80)
    result shouldContain "<redacted: 300 chars>"
    result shouldNotContain longOld
    result shouldNotContain longNew
  }

  test("TextEditTool.Args logContent(truncateLongFields=true) truncates oldString and newString at first newline") {
    val args =
      TextEditTool.Args(
        filePath = "/tmp/foo.kt",
        oldString = "first line\nsecond line",
        newString = "new first\nnew second",
      )
    val result = args.logContent(truncateLongFields = true)

    result shouldContain "first line<redacted: 22 chars>"
    result shouldContain "new first<redacted: 20 chars>"
    result shouldNotContain "second line"
    result shouldNotContain "new second"
  }

  test("TextEditTool.Args logContent(truncateLongFields=true) includes replaceAll flag") {
    val args = TextEditTool.Args(filePath = "/tmp/foo.kt", oldString = "x", newString = "y", replaceAll = true)
    val result = args.logContent(truncateLongFields = true)

    result shouldContain "true"
  }
}
