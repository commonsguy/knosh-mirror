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

  test("TextWriteTool.Args logContent(truncateLongFields=true) redacts content") {
    val args = TextWriteTool.Args(content = "hello world", filePath = "/tmp/foo.txt")
    val result = args.logContent(truncateLongFields = true)

    result shouldContain "/tmp/foo.txt"
    result shouldContain "<redacted: 11 chars>"
    result shouldNotContain "hello world"
  }

  // TextEditTool.Args

  test("TextEditTool.Args logContent(truncateLongFields=false) returns full toString") {
    val args = TextEditTool.Args(
      filePath = "/tmp/foo.kt",
      oldString = "foo",
      newString = "bar",
    )

    args.logContent(truncateLongFields = false) shouldBe args.toString()
  }

  test("TextEditTool.Args logContent(truncateLongFields=true) redacts oldString and newString") {
    val args = TextEditTool.Args(
      filePath = "/tmp/foo.kt",
      oldString = "old content here",
      newString = "new content here",
    )
    val result = args.logContent(truncateLongFields = true)

    result shouldContain "/tmp/foo.kt"
    result shouldContain "<redacted: 16 chars>"
    result shouldNotContain "old content here"
    result shouldNotContain "new content here"
  }

  test("TextEditTool.Args logContent(truncateLongFields=true) includes replaceAll flag") {
    val args = TextEditTool.Args(
      filePath = "/tmp/foo.kt",
      oldString = "x",
      newString = "y",
      replaceAll = true,
    )
    val result = args.logContent(truncateLongFields = true)

    result shouldContain "true"
  }
}
