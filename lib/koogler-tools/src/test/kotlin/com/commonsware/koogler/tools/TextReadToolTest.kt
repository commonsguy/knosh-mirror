package com.commonsware.koogler.tools

import ai.koog.agents.core.tools.ToolException
import de.infix.testBalloon.framework.core.testSuite
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import kotlin.io.path.writeBytes
import kotlin.io.path.writeText
import kotlinx.coroutines.Dispatchers

val TextReadToolTest by testSuite {
  val tool = TextReadTool(Dispatchers.IO)

  fun args(filePath: String, offset: Int = 1, limit: Int = 2000) =
    TextReadTool.Args(filePath = filePath, offset = offset, limit = limit)

  testFixture { TempDirRegistry() } closeWith
    { testsSucceeded ->
      if (testsSucceeded) deleteAll()
    } asParameterForEach
    {

      // ── Validation ────────────────────────────────────────────────────────────

      test("offset less than 1 throws") { registry ->
        val dir = registry.create("read-tool-test")
        val file = dir.resolve("file.txt").also { it.writeText("hello") }
        shouldThrow<ToolException.ValidationFailure> { tool.execute(args(file.toString(), offset = 0)) }
      }

      test("limit less than 1 throws") { registry ->
        val dir = registry.create("read-tool-test")
        val file = dir.resolve("file.txt").also { it.writeText("hello") }
        shouldThrow<ToolException.ValidationFailure> { tool.execute(args(file.toString(), limit = 0)) }
      }

      // ── Non-existent path ─────────────────────────────────────────────────────

      test("missing file whose parent does not exist throws error without suggestions") { _ ->
        val missing = java.nio.file.Path.of("/no-such-parent-koogler-xyz-123/file.txt")

        val ex = shouldThrow<ToolException.ValidationFailure> { tool.execute(args(missing.toString())) }

        ex.message shouldContain "File not found"
        ex.message shouldNotContain "Did you mean"
      }

      test("missing file with no similar names throws plain error") { registry ->
        val dir = registry.create("read-tool-test")
        val missing = dir.resolve("zzznomatch.txt")
        val ex = shouldThrow<ToolException.ValidationFailure> { tool.execute(args(missing.toString())) }
        ex.message shouldContain "File not found"
        ex.message shouldNotContain "Did you mean"
      }

      test("missing file with similar names includes suggestions") { registry ->
        val dir = registry.create("read-tool-test")
        dir.resolve("config.json").writeText("content")
        // "config" is a substring of "config.json", so it matches the suggestion filter
        val missing = dir.resolve("config")
        val ex = shouldThrow<ToolException.ValidationFailure> { tool.execute(args(missing.toString())) }
        ex.message shouldContain "Did you mean one of these?"
        ex.message shouldContain "config.json"
      }

      test("missing file whose name contains an existing entry's name includes that entry as a suggestion") { registry
        ->
        val dir = registry.create("read-tool-test")

        dir.resolve("bar.kt").writeText("content")

        val missing = dir.resolve("foobar.kt")
        val ex = shouldThrow<ToolException.ValidationFailure> { tool.execute(args(missing.toString())) }

        ex.message shouldContain "Did you mean one of these?"
        ex.message shouldContain "bar.kt"
      }

      // ── Directory listing ─────────────────────────────────────────────────────

      test("reading a directory lists sorted entries with trailing slash for subdirs") { registry ->
        val dir = registry.create("read-tool-test")
        dir.resolve("beta.txt").writeText("b")
        dir.resolve("alpha.txt").writeText("a")
        dir.resolve("subdir").toFile().mkdir()

        val result = tool.execute(args(dir.toString()))

        result shouldContain "<type>directory</type>"
        result shouldContain "alpha.txt"
        result shouldContain "beta.txt"
        result shouldContain "subdir/"
        // verify sorted: alpha before beta
        val alphaBeforeBeta = result.indexOf("alpha.txt") < result.indexOf("beta.txt")
        alphaBeforeBeta shouldBe true
      }

      test("directory listing shows entry count when not truncated") { registry ->
        val dir = registry.create("read-tool-test")
        dir.resolve("a.txt").writeText("a")
        dir.resolve("b.txt").writeText("b")

        val result = tool.execute(args(dir.toString()))

        result shouldContain "(2 entries)"
      }

      test("directory listing applies offset and limit") { registry ->
        val dir = registry.create("read-tool-test")
        dir.resolve("a.txt").writeText("a")
        dir.resolve("b.txt").writeText("b")
        dir.resolve("c.txt").writeText("c")

        val result = tool.execute(args(dir.toString(), offset = 2, limit = 1))

        result shouldContain "b.txt"
        result shouldNotContain "a.txt"
        result shouldNotContain "c.txt"
      }

      test("directory listing shows truncation message when limit exceeded") { registry ->
        val dir = registry.create("read-tool-test")
        dir.resolve("a.txt").writeText("a")
        dir.resolve("b.txt").writeText("b")
        dir.resolve("c.txt").writeText("c")

        val result = tool.execute(args(dir.toString(), limit = 2))

        result shouldContain "Showing 2 of 3 entries"
        result shouldContain "offset"
      }

      // ── Binary file detection ─────────────────────────────────────────────────

      test("binary file detected by high non-printable byte ratio throws") { registry ->
        val dir = registry.create("read-tool-test")
        // 0x01 bytes: non-printable (< 0x09 TAB), not null — 50 of 100 = 50% > 30% threshold
        val bytes = ByteArray(100) { i -> if (i < 50) 0x01.toByte() else 'A'.code.toByte() }
        val file = dir.resolve("non-binary-ext.xyz").also { it.writeBytes(bytes) }

        val ex = shouldThrow<ToolException.ValidationFailure> { tool.execute(args(file.toString())) }

        ex.message shouldContain "Cannot read binary file"
      }

      test("binary file by extension throws") { registry ->
        val dir = registry.create("read-tool-test")
        val bytes = ByteArray(100) { if (it == 10) 0x00 else 0x41 }
        val file = dir.resolve("data.bin2").also { it.writeBytes(bytes) }
        val ex = shouldThrow<ToolException.ValidationFailure> { tool.execute(args(file.toString())) }
        ex.message shouldContain "Cannot read binary file"
      }

      test("binary file detected by extension alone throws without content check") { registry ->
        val dir = registry.create("read-tool-test")
        // .bin is in BINARY_EXTENSIONS; content is all printable so content detection would not flag it
        val bytes = ByteArray(100) { 'A'.code.toByte() }
        val file = dir.resolve("data.bin").also { it.writeBytes(bytes) }

        val ex = shouldThrow<ToolException.ValidationFailure> { tool.execute(args(file.toString())) }

        ex.message shouldContain "Cannot read binary file"
      }

      test("binary file detected by non-printable bytes in range 14 to 31 throws") { registry ->
        val dir = registry.create("read-tool-test")
        // 0x1E (Record Separator, decimal 30) is >= TAB_BYTE (9), so the first OR condition is false.
        // It is in [14, 32), so the second OR condition is true and it counts as non-printable.
        // 50 of 100 bytes = 50% exceeds the 30% threshold → detected as binary.
        val bytes = ByteArray(100) { i -> if (i < 50) 0x1E.toByte() else 'A'.code.toByte() }
        val file = dir.resolve("data.xyz").also { it.writeBytes(bytes) }

        val ex = shouldThrow<ToolException.ValidationFailure> { tool.execute(args(file.toString())) }

        ex.message shouldContain "Cannot read binary file"
      }

      // ── Text file reading ─────────────────────────────────────────────────────

      test("relative filePath is resolved against user.dir") { _ ->
        val relativeName = "relative-read-tool-test-$$.txt"
        val absolutePath = java.nio.file.Path.of(System.getProperty("user.dir")).resolve(relativeName)

        absolutePath.writeText("hello world")

        try {
          val result = tool.execute(args(relativeName))

          result shouldContain "1: hello world"
        } finally {
          absolutePath.toFile().delete()
        }
      }

      test("reading a file returns structured output with line numbers") { registry ->
        val dir = registry.create("read-tool-test")
        val file = dir.resolve("hello.txt").also { it.writeText("line one\nline two\nline three") }

        val result = tool.execute(args(file.toString()))

        result shouldContain "<path>$file</path>"
        result shouldContain "<type>file</type>"
        result shouldContain "<content>"
        result shouldContain "1: line one"
        result shouldContain "2: line two"
        result shouldContain "3: line three"
        result shouldContain "</content>"
      }

      test("offset skips earlier lines and starts numbering correctly") { registry ->
        val dir = registry.create("read-tool-test")
        val file = dir.resolve("lines.txt").also { it.writeText("one\ntwo\nthree\nfour") }

        val result = tool.execute(args(file.toString(), offset = 3))

        result shouldContain "3: three"
        result shouldContain "4: four"
        result shouldNotContain "1: one"
        result shouldNotContain "2: two"
      }

      test("limit caps number of lines returned") { registry ->
        val dir = registry.create("read-tool-test")
        val file = dir.resolve("lines.txt").also { it.writeText("one\ntwo\nthree\nfour") }

        val result = tool.execute(args(file.toString(), limit = 2))

        result shouldContain "1: one"
        result shouldContain "2: two"
        result shouldNotContain "3: three"
      }

      test("end-of-file message shown when all lines read") { registry ->
        val dir = registry.create("read-tool-test")
        val file = dir.resolve("small.txt").also { it.writeText("only\ntwo") }

        val result = tool.execute(args(file.toString()))

        result shouldContain "End of file - total 2 lines"
      }

      test("has-more-lines message shown with offset hint when limit reached") { registry ->
        val dir = registry.create("read-tool-test")
        val file = dir.resolve("lines.txt").also { it.writeText("one\ntwo\nthree") }

        val result = tool.execute(args(file.toString(), limit = 2))

        result shouldContain "Showing lines 1-2"
        result shouldContain "offset=3"
      }

      test("line longer than 2000 chars is truncated with suffix") { registry ->
        val dir = registry.create("read-tool-test")
        val longLine = "x".repeat(2100)
        val file = dir.resolve("long.txt").also { it.writeText(longLine) }

        val result = tool.execute(args(file.toString()))

        result shouldContain "... (line truncated to 2000 chars)"
        result shouldNotContain "x".repeat(2100)
      }

      test("byte cap produces truncated-by-bytes message") { registry ->
        val dir = registry.create("read-tool-test")
        // Write enough lines to exceed 50 KB: 100 chars per line × 600 lines = ~60 KB
        val line = "a".repeat(99) // 99 chars + newline = 100 bytes per line
        val content = (1..600).joinToString("\n") { line }
        val file = dir.resolve("big.txt").also { it.writeText(content) }

        val result = tool.execute(args(file.toString()))

        result shouldContain "Output capped at 50 KB"
        result shouldContain "offset="
      }

      test("empty file returns end-of-file message with 0 lines") { registry ->
        val dir = registry.create("read-tool-test")
        val file = dir.resolve("empty.txt").also { it.writeText("") }

        val result = tool.execute(args(file.toString()))

        result shouldContain "End of file - total 0 lines"
      }

      test("offset out of range throws") { registry ->
        val dir = registry.create("read-tool-test")
        val file = dir.resolve("short.txt").also { it.writeText("one\ntwo") }

        val ex = shouldThrow<ToolException.ValidationFailure> { tool.execute(args(file.toString(), offset = 10)) }
        ex.message shouldContain "Offset 10 is out of range"
      }
    }
}
