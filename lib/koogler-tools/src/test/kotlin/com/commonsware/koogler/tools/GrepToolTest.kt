package com.commonsware.koogler.tools

import de.infix.testBalloon.framework.core.testSuite
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.FileTime
import kotlinx.coroutines.Dispatchers

val GrepToolTest by testSuite {
  val tool = GrepTool(Dispatchers.IO)

  fun makeTempTree(vararg entries: Pair<String, String>): Path {
    val root = Files.createTempDirectory("koogler-grep-test")

    for ((rel, content) in entries) {
      val file = root.resolve(rel)

      Files.createDirectories(file.parent)
      Files.writeString(file, content)
    }

    return root
  }

  fun args(pattern: String, path: String? = null, include: String? = null) =
    GrepTool.Args(pattern = pattern, path = path, include = include)

  // ── Basic matching ────────────────────────────────────────────────────────

  test("single matching line returns file path, line number, and line text") {
    val root = makeTempTree("file.txt" to "hello world\nno match here\n")

    val result = tool.execute(args("hello", root.toString()))

    result shouldContain root.resolve("file.txt").toString()
    result shouldContain "Line 1"
    result shouldContain "hello world"
  }

  test("multiple matches in one file are all returned") {
    val root = makeTempTree("file.txt" to "match one\nskip\nmatch two\nmatch three\n")

    val result = tool.execute(args("match", root.toString()))

    result shouldContain "Line 1"
    result shouldContain "match one"
    result shouldContain "Line 3"
    result shouldContain "match two"
    result shouldContain "Line 4"
    result shouldContain "match three"
  }

  test("matches across multiple files are all returned") {
    val root = makeTempTree("a.txt" to "alpha match\n", "b.txt" to "beta match\n")

    val result = tool.execute(args("match", root.toString()))

    result shouldContain root.resolve("a.txt").toString()
    result shouldContain "alpha match"
    result shouldContain root.resolve("b.txt").toString()
    result shouldContain "beta match"
  }

  // ── No matches ───────────────────────────────────────────────────────────

  test("no matches returns 'No matches found'") {
    val root = makeTempTree("file.txt" to "no hit here\n")

    val result = tool.execute(args("xyz_not_present", root.toString()))

    result shouldBe "No matches found"
  }

  // ── Sort order ────────────────────────────────────────────────────────────

  test("results are sorted with most recently modified file first") {
    val root = makeTempTree("older.txt" to "target line\n", "newer.txt" to "target line\n")
    val olderPath = root.resolve("older.txt")
    val newerPath = root.resolve("newer.txt")

    Files.setLastModifiedTime(olderPath, FileTime.fromMillis(1000L))
    Files.setLastModifiedTime(newerPath, FileTime.fromMillis(2000L))

    val result = tool.execute(args("target", root.toString()))

    (result.indexOf("newer.txt") < result.indexOf("older.txt")) shouldBe true
  }

  // ── Truncation ────────────────────────────────────────────────────────────

  test("results are truncated at 100 with note appended") {
    val content = (1..101).joinToString("\n") { "matching line $it" } + "\n"
    val root = makeTempTree("file.txt" to content)

    val result = tool.execute(args("matching line", root.toString()))

    result.lines().count { it.trimStart().startsWith("Line ") } shouldBe 100
    result shouldContain "Results truncated"
  }

  // ── include glob filter ───────────────────────────────────────────────────

  test("include glob restricts which files are searched") {
    val root = makeTempTree("source.kt" to "target match\n", "notes.txt" to "target match\n")

    val result = tool.execute(args("target", root.toString(), include = "*.kt"))

    result shouldContain root.resolve("source.kt").toString()
    result shouldNotContain root.resolve("notes.txt").toString()
  }

  test("null include searches all files") {
    val root = makeTempTree("source.kt" to "target match\n", "notes.txt" to "target match\n")

    val result = tool.execute(args("target", root.toString()))

    result shouldContain root.resolve("source.kt").toString()
    result shouldContain root.resolve("notes.txt").toString()
  }

  // ── path argument ─────────────────────────────────────────────────────────

  test("explicit path argument scopes search to that subdirectory") {
    val root = makeTempTree("src/sub/Foo.kt" to "target match\n", "other/sub/Bar.kt" to "target match\n")

    val result = tool.execute(args("target", root.resolve("src").toString()))

    result shouldContain root.resolve("src/sub/Foo.kt").toString()
    result shouldNotContain root.resolve("other/sub/Bar.kt").toString()
  }

  // ── Input validation ──────────────────────────────────────────────────────

  test("invalid regex pattern throws") {
    val root = makeTempTree("file.txt" to "content\n")

    shouldThrow<IllegalArgumentException> { tool.execute(args("[invalid", root.toString())) }
  }

  test("non-existent path throws") {
    shouldThrow<IllegalArgumentException> { tool.execute(args("pattern", "/nonexistent/path/koogler-grep-xyz")) }
  }

  test("path pointing to a file instead of a directory throws") {
    val root = makeTempTree("file.txt" to "content\n")

    shouldThrow<IllegalArgumentException> { tool.execute(args("pattern", root.resolve("file.txt").toString())) }
  }

  // ── Binary / unreadable files ──────────────────────────────────────────────

  test("binary files are silently skipped") {
    val root = Files.createTempDirectory("koogler-grep-test")
    val binaryFile = root.resolve("data.bin")
    val textFile = root.resolve("text.txt")

    Files.write(binaryFile, byteArrayOf(0xFF.toByte(), 0xFE.toByte(), 0x00.toByte(), 0x01.toByte()))
    Files.writeString(textFile, "target match\n")

    val result = tool.execute(args("target", root.toString()))

    result shouldContain textFile.toString()
    result shouldNotContain binaryFile.toString()
  }

  // ── Line truncation ───────────────────────────────────────────────────────

  test("very long matching lines are truncated to 2000 chars with ellipsis appended") {
    val longLine = "match " + "x".repeat(3000)
    val root = makeTempTree("file.txt" to "$longLine\n")

    val result = tool.execute(args("match", root.toString()))

    val lineText = result.lines().first { it.trimStart().startsWith("Line ") }.substringAfter(": ")

    lineText.endsWith("...") shouldBe true
    lineText.length shouldBe 2003
  }
}
