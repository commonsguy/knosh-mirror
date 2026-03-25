package com.commonsware.koogler.tools

import de.infix.testBalloon.framework.core.testSuite
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import java.nio.file.Files
import kotlin.io.path.writeBytes
import kotlin.io.path.writeText
import kotlinx.coroutines.Dispatchers

val TextReadToolTest by testSuite {
  val tool = TextReadTool(Dispatchers.IO)

  fun args(filePath: String, offset: Int = 1, limit: Int = 2000) =
    TextReadTool.Args(filePath = filePath, offset = offset, limit = limit)

  // ── Validation ────────────────────────────────────────────────────────────

  test("offset less than 1 throws") {
    val dir = Files.createTempDirectory("read-tool-test")
    val file = dir.resolve("file.txt").also { it.writeText("hello") }
    shouldThrow<IllegalArgumentException> { tool.execute(args(file.toString(), offset = 0)) }
  }

  test("limit less than 1 throws") {
    val dir = Files.createTempDirectory("read-tool-test")
    val file = dir.resolve("file.txt").also { it.writeText("hello") }
    shouldThrow<IllegalArgumentException> { tool.execute(args(file.toString(), limit = 0)) }
  }

  // ── Non-existent path ─────────────────────────────────────────────────────

  test("missing file with no similar names throws plain error") {
    val dir = Files.createTempDirectory("read-tool-test")
    val missing = dir.resolve("zzznomatch.txt")
    val ex = shouldThrow<IllegalArgumentException> { tool.execute(args(missing.toString())) }
    ex.message shouldContain "File not found"
    ex.message shouldNotContain "Did you mean"
  }

  test("missing file with similar names includes suggestions") {
    val dir = Files.createTempDirectory("read-tool-test")
    dir.resolve("config.json").writeText("content")
    // "config" is a substring of "config.json", so it matches the suggestion filter
    val missing = dir.resolve("config")
    val ex = shouldThrow<IllegalArgumentException> { tool.execute(args(missing.toString())) }
    ex.message shouldContain "Did you mean one of these?"
    ex.message shouldContain "config.json"
  }

  // ── Directory listing ─────────────────────────────────────────────────────

  test("reading a directory lists sorted entries with trailing slash for subdirs") {
    val dir = Files.createTempDirectory("read-tool-test")
    dir.resolve("beta.txt").writeText("b")
    dir.resolve("alpha.txt").writeText("a")
    Files.createDirectory(dir.resolve("subdir"))

    val result = tool.execute(args(dir.toString()))

    result shouldContain "<type>directory</type>"
    result shouldContain "alpha.txt"
    result shouldContain "beta.txt"
    result shouldContain "subdir/"
    // verify sorted: alpha before beta
    val alphaBeforeBeta = result.indexOf("alpha.txt") < result.indexOf("beta.txt")
    alphaBeforeBeta shouldBe true
  }

  test("directory listing shows entry count when not truncated") {
    val dir = Files.createTempDirectory("read-tool-test")
    dir.resolve("a.txt").writeText("a")
    dir.resolve("b.txt").writeText("b")

    val result = tool.execute(args(dir.toString()))

    result shouldContain "(2 entries)"
  }

  test("directory listing applies offset and limit") {
    val dir = Files.createTempDirectory("read-tool-test")
    dir.resolve("a.txt").writeText("a")
    dir.resolve("b.txt").writeText("b")
    dir.resolve("c.txt").writeText("c")

    val result = tool.execute(args(dir.toString(), offset = 2, limit = 1))

    result shouldContain "b.txt"
    result shouldNotContain "a.txt"
    result shouldNotContain "c.txt"
  }

  test("directory listing shows truncation message when limit exceeded") {
    val dir = Files.createTempDirectory("read-tool-test")
    dir.resolve("a.txt").writeText("a")
    dir.resolve("b.txt").writeText("b")
    dir.resolve("c.txt").writeText("c")

    val result = tool.execute(args(dir.toString(), limit = 2))

    result shouldContain "Showing 2 of 3 entries"
    result shouldContain "offset"
  }

  // ── Binary file detection ─────────────────────────────────────────────────

  test("binary file by extension throws") {
    val dir = Files.createTempDirectory("read-tool-test")
    val file = dir.resolve("archive.zip").also { it.writeBytes(byteArrayOf(0x50, 0x4B, 0x03, 0x04)) }
    val ex = shouldThrow<IllegalArgumentException> { tool.execute(args(file.toString())) }
    ex.message shouldContain "Cannot read binary file"
  }

  test("binary file by null byte throws") {
    val dir = Files.createTempDirectory("read-tool-test")
    val bytes = ByteArray(100) { if (it == 10) 0x00 else 0x41 }
    val file = dir.resolve("data.bin2").also { it.writeBytes(bytes) }
    val ex = shouldThrow<IllegalArgumentException> { tool.execute(args(file.toString())) }
    ex.message shouldContain "Cannot read binary file"
  }

  // ── Text file reading ─────────────────────────────────────────────────────

  test("reading a file returns structured output with line numbers") {
    val dir = Files.createTempDirectory("read-tool-test")
    val file = dir.resolve("hello.txt").also { it.writeText("line one\nline two\nline three") }

    val result = tool.execute(args(file.toString()))

    result shouldContain "<path>${file}</path>"
    result shouldContain "<type>file</type>"
    result shouldContain "<content>"
    result shouldContain "1: line one"
    result shouldContain "2: line two"
    result shouldContain "3: line three"
    result shouldContain "</content>"
  }

  test("offset skips earlier lines and starts numbering correctly") {
    val dir = Files.createTempDirectory("read-tool-test")
    val file = dir.resolve("lines.txt").also { it.writeText("one\ntwo\nthree\nfour") }

    val result = tool.execute(args(file.toString(), offset = 3))

    result shouldContain "3: three"
    result shouldContain "4: four"
    result shouldNotContain "1: one"
    result shouldNotContain "2: two"
  }

  test("limit caps number of lines returned") {
    val dir = Files.createTempDirectory("read-tool-test")
    val file = dir.resolve("lines.txt").also { it.writeText("one\ntwo\nthree\nfour") }

    val result = tool.execute(args(file.toString(), limit = 2))

    result shouldContain "1: one"
    result shouldContain "2: two"
    result shouldNotContain "3: three"
  }

  test("end-of-file message shown when all lines read") {
    val dir = Files.createTempDirectory("read-tool-test")
    val file = dir.resolve("small.txt").also { it.writeText("only\ntwo") }

    val result = tool.execute(args(file.toString()))

    result shouldContain "End of file - total 2 lines"
  }

  test("has-more-lines message shown with offset hint when limit reached") {
    val dir = Files.createTempDirectory("read-tool-test")
    val file = dir.resolve("lines.txt").also { it.writeText("one\ntwo\nthree") }

    val result = tool.execute(args(file.toString(), limit = 2))

    result shouldContain "Showing lines 1-2"
    result shouldContain "offset=3"
  }

  test("line longer than 2000 chars is truncated with suffix") {
    val dir = Files.createTempDirectory("read-tool-test")
    val longLine = "x".repeat(2100)
    val file = dir.resolve("long.txt").also { it.writeText(longLine) }

    val result = tool.execute(args(file.toString()))

    result shouldContain "... (line truncated to 2000 chars)"
    result shouldNotContain "x".repeat(2100)
  }

  test("byte cap produces truncated-by-bytes message") {
    val dir = Files.createTempDirectory("read-tool-test")
    // Write enough lines to exceed 50 KB: 100 chars per line × 600 lines = ~60 KB
    val line = "a".repeat(99) // 99 chars + newline = 100 bytes per line
    val content = (1..600).joinToString("\n") { line }
    val file = dir.resolve("big.txt").also { it.writeText(content) }

    val result = tool.execute(args(file.toString()))

    result shouldContain "Output capped at 50 KB"
    result shouldContain "offset="
  }

  test("empty file returns end-of-file message with 0 lines") {
    val dir = Files.createTempDirectory("read-tool-test")
    val file = dir.resolve("empty.txt").also { it.writeText("") }

    val result = tool.execute(args(file.toString()))

    result shouldContain "End of file - total 0 lines"
  }

  test("offset out of range throws") {
    val dir = Files.createTempDirectory("read-tool-test")
    val file = dir.resolve("short.txt").also { it.writeText("one\ntwo") }

    val ex = shouldThrow<IllegalArgumentException> { tool.execute(args(file.toString(), offset = 10)) }
    ex.message shouldContain "Offset 10 is out of range"
  }
}
