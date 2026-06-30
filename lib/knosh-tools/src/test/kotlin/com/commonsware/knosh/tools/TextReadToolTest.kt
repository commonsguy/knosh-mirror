package com.commonsware.knosh.tools

import ai.koog.agents.core.tools.ToolException
import de.infix.testBalloon.framework.core.testSuite
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import kotlinx.coroutines.Dispatchers

val TextReadToolTest by testSuite {
  fun args(filePath: String, offset: Int = 1, limit: Int = 2000) =
    TextReadTool.Args(filePath = filePath, offset = offset, limit = limit)

  testFixture { FakeContext() } closeWith
    { testsSucceeded ->
      if (testsSucceeded) Unit // FakeContext.close() is called by AutoCloseable
    } asParameterForEach
    {
      // ── Validation ────────────────────────────────────────────────────────────

      test("offset less than 1 throws") { fakeCtx ->
        val tool = TextReadTool(Dispatchers.IO, fakeCtx.context)

        fakeCtx.fakeFs.write(fakeCtx.workDir / "file.txt") { writeUtf8("hello") }
        shouldThrow<ToolException.ValidationFailure> { tool.execute(args("/work/file.txt", offset = 0)) }
      }

      test("limit less than 1 throws") { fakeCtx ->
        val tool = TextReadTool(Dispatchers.IO, fakeCtx.context)

        fakeCtx.fakeFs.write(fakeCtx.workDir / "file.txt") { writeUtf8("hello") }
        shouldThrow<ToolException.ValidationFailure> { tool.execute(args("/work/file.txt", limit = 0)) }
      }

      // ── Non-existent path ─────────────────────────────────────────────────

      test("missing file whose parent does not exist throws error without suggestions") { fakeCtx ->
        val tool = TextReadTool(Dispatchers.IO, fakeCtx.context)
        val missing = "/no-such-parent-knosh-xyz-123/file.txt"

        val ex = shouldThrow<ToolException.ValidationFailure> { tool.execute(args(missing)) }

        ex.message shouldContain "File not found"
        ex.message shouldNotContain "Did you mean"
      }

      test("missing file with no similar names throws plain error") { fakeCtx ->
        val tool = TextReadTool(Dispatchers.IO, fakeCtx.context)
        val missing = "/work/zzznomatch.txt"
        val ex = shouldThrow<ToolException.ValidationFailure> { tool.execute(args(missing)) }
        ex.message shouldContain "File not found"
        ex.message shouldNotContain "Did you mean"
      }

      test("missing file with similar names includes suggestions") { fakeCtx ->
        val tool = TextReadTool(Dispatchers.IO, fakeCtx.context)

        fakeCtx.fakeFs.write(fakeCtx.workDir / "config.json") { writeUtf8("content") }
        // "config" is a substring of "config.json", so it matches the suggestion filter
        val missing = "/work/config"
        val ex = shouldThrow<ToolException.ValidationFailure> { tool.execute(args(missing)) }
        ex.message shouldContain "Did you mean one of these?"
        ex.message shouldContain "config.json"
      }

      test("missing file whose name contains an existing entry's name includes that entry as a suggestion") { fakeCtx ->
        val tool = TextReadTool(Dispatchers.IO, fakeCtx.context)

        fakeCtx.fakeFs.write(fakeCtx.workDir / "bar.kt") { writeUtf8("content") }

        val missing = "/work/foobar.kt"
        val ex = shouldThrow<ToolException.ValidationFailure> { tool.execute(args(missing)) }

        ex.message shouldContain "Did you mean one of these?"
        ex.message shouldContain "bar.kt"
      }

      // ── Directory listing ─────────────────────────────────────────────────────

      test("reading a directory lists sorted entries with trailing slash for subdirs") { fakeCtx ->
        val tool = TextReadTool(Dispatchers.IO, fakeCtx.context)

        fakeCtx.fakeFs.write(fakeCtx.workDir / "beta.txt") { writeUtf8("b") }
        fakeCtx.fakeFs.write(fakeCtx.workDir / "alpha.txt") { writeUtf8("a") }
        fakeCtx.fakeFs.createDirectories(fakeCtx.workDir / "subdir")

        val result = tool.execute(args("/work"))

        result shouldContain "<type>directory</type>"
        result shouldContain "alpha.txt"
        result shouldContain "beta.txt"
        result shouldContain "subdir/"
        // verify sorted: alpha before beta
        val alphaBeforeBeta = result.indexOf("alpha.txt") < result.indexOf("beta.txt")
        alphaBeforeBeta shouldBe true
      }

      test("directory listing shows entry count when not truncated") { fakeCtx ->
        val tool = TextReadTool(Dispatchers.IO, fakeCtx.context)

        fakeCtx.fakeFs.write(fakeCtx.workDir / "a.txt") { writeUtf8("a") }
        fakeCtx.fakeFs.write(fakeCtx.workDir / "b.txt") { writeUtf8("b") }

        val result = tool.execute(args("/work"))

        result shouldContain "(2 entries)"
      }

      test("directory listing applies offset and limit") { fakeCtx ->
        val tool = TextReadTool(Dispatchers.IO, fakeCtx.context)

        fakeCtx.fakeFs.write(fakeCtx.workDir / "a.txt") { writeUtf8("a") }
        fakeCtx.fakeFs.write(fakeCtx.workDir / "b.txt") { writeUtf8("b") }
        fakeCtx.fakeFs.write(fakeCtx.workDir / "c.txt") { writeUtf8("c") }

        val result = tool.execute(args("/work", offset = 2, limit = 1))

        result shouldContain "b.txt"
        result shouldNotContain "a.txt"
        result shouldNotContain "c.txt"
      }

      test("directory listing shows truncation message when limit exceeded") { fakeCtx ->
        val tool = TextReadTool(Dispatchers.IO, fakeCtx.context)

        fakeCtx.fakeFs.write(fakeCtx.workDir / "a.txt") { writeUtf8("a") }
        fakeCtx.fakeFs.write(fakeCtx.workDir / "b.txt") { writeUtf8("b") }
        fakeCtx.fakeFs.write(fakeCtx.workDir / "c.txt") { writeUtf8("c") }

        val result = tool.execute(args("/work", limit = 2))

        result shouldContain "Showing 2 of 3 entries"
        result shouldContain "offset"
      }

      // ── Binary file detection ─────────────────────────────────────────────────

      test("binary file detected by high non-printable byte ratio throws") { fakeCtx ->
        val tool = TextReadTool(Dispatchers.IO, fakeCtx.context)
        // 0x01 bytes: non-printable (< 0x09 TAB), not null — 50 of 100 = 50% > 30% threshold
        val bytes = ByteArray(100) { i -> if (i < 50) 0x01.toByte() else 'A'.code.toByte() }

        fakeCtx.fakeFs.write(fakeCtx.workDir / "non-binary-ext.xyz") { write(bytes) }

        val ex = shouldThrow<ToolException.ValidationFailure> { tool.execute(args("/work/non-binary-ext.xyz")) }

        ex.message shouldContain "Cannot read binary file"
      }

      test("binary file by extension throws") { fakeCtx ->
        val tool = TextReadTool(Dispatchers.IO, fakeCtx.context)
        val bytes = ByteArray(100) { if (it == 10) 0x00 else 0x41 }

        fakeCtx.fakeFs.write(fakeCtx.workDir / "data.bin") { write(bytes) }

        val ex = shouldThrow<ToolException.ValidationFailure> { tool.execute(args("/work/data.bin")) }

        ex.message shouldContain "Cannot read binary file"
      }

      test("binary file detected by extension alone throws without content check") { fakeCtx ->
        val tool = TextReadTool(Dispatchers.IO, fakeCtx.context)
        // .bin is in BINARY_EXTENSIONS; content is all printable so content detection would not flag it
        val bytes = ByteArray(100) { 'A'.code.toByte() }

        fakeCtx.fakeFs.write(fakeCtx.workDir / "data.bin") { write(bytes) }

        val ex = shouldThrow<ToolException.ValidationFailure> { tool.execute(args("/work/data.bin")) }

        ex.message shouldContain "Cannot read binary file"
      }

      test("binary file detected by null byte throws") { fakeCtx ->
        val tool = TextReadTool(Dispatchers.IO, fakeCtx.context)

        fakeCtx.fakeFs.write(fakeCtx.workDir / "data.bin") {
          write(byteArrayOf(0x00.toByte(), 0x01.toByte(), 0x02.toByte()))
        }

        val ex = shouldThrow<ToolException.ValidationFailure> { tool.execute(args("/work/data.bin")) }

        ex.message shouldContain "Cannot read binary file"
      }

      test("binary file detected by non-printable bytes in range 14 to 31 throws") { fakeCtx ->
        val tool = TextReadTool(Dispatchers.IO, fakeCtx.context)
        // 0x1E (Record Separator, decimal 30) is >= TAB_BYTE (9), so the first OR condition is false.
        // It is in [14, 32), so the second OR condition is true and it counts as non-printable.
        // 50 of 100 bytes = 50% exceeds the 30% threshold → detected as binary.
        val bytes = ByteArray(100) { i -> if (i < 50) 0x1E.toByte() else 'A'.code.toByte() }

        fakeCtx.fakeFs.write(fakeCtx.workDir / "data.xyz") { write(bytes) }

        val ex = shouldThrow<ToolException.ValidationFailure> { tool.execute(args("/work/data.xyz")) }

        ex.message shouldContain "Cannot read binary file"
      }

      // ── Text file reading ─────────────────────────────────────────────────────

      test("reading a file returns structured output with line numbers") { fakeCtx ->
        val tool = TextReadTool(Dispatchers.IO, fakeCtx.context)

        fakeCtx.fakeFs.write(fakeCtx.workDir / "hello.txt") { writeUtf8("line one\nline two\nline three") }

        val result = tool.execute(args("/work/hello.txt"))

        result shouldContain "<path>/work/hello.txt</path>"
        result shouldContain "<type>file</type>"
        result shouldContain "<content>"
        result shouldContain "1: line one"
        result shouldContain "2: line two"
        result shouldContain "3: line three"
        result shouldContain "</content>"
      }

      test("offset skips earlier lines and starts numbering correctly") { fakeCtx ->
        val tool = TextReadTool(Dispatchers.IO, fakeCtx.context)

        fakeCtx.fakeFs.write(fakeCtx.workDir / "lines.txt") { writeUtf8("one\ntwo\nthree\nfour") }

        val result = tool.execute(args("/work/lines.txt", offset = 3))

        result shouldContain "3: three"
        result shouldContain "4: four"
        result shouldNotContain "1: one"
        result shouldNotContain "2: two"
      }

      test("limit caps number of lines returned") { fakeCtx ->
        val tool = TextReadTool(Dispatchers.IO, fakeCtx.context)

        fakeCtx.fakeFs.write(fakeCtx.workDir / "lines.txt") { writeUtf8("one\ntwo\nthree\nfour") }

        val result = tool.execute(args("/work/lines.txt", limit = 2))

        result shouldContain "1: one"
        result shouldContain "2: two"
        result shouldNotContain "3: three"
      }

      test("end-of-file message shown when all lines read") { fakeCtx ->
        val tool = TextReadTool(Dispatchers.IO, fakeCtx.context)

        fakeCtx.fakeFs.write(fakeCtx.workDir / "small.txt") { writeUtf8("only\ntwo") }

        val result = tool.execute(args("/work/small.txt"))

        result shouldContain "End of file - total 2 lines"
      }

      test("has-more-lines message shown with offset hint when limit reached") { fakeCtx ->
        val tool = TextReadTool(Dispatchers.IO, fakeCtx.context)

        fakeCtx.fakeFs.write(fakeCtx.workDir / "lines.txt") { writeUtf8("one\ntwo\nthree") }

        val result = tool.execute(args("/work/lines.txt", limit = 2))

        result shouldContain "Showing lines 1-2"
        result shouldContain "offset=3"
      }

      test("line longer than 2000 chars is truncated with suffix") { fakeCtx ->
        val tool = TextReadTool(Dispatchers.IO, fakeCtx.context)
        val longLine = "x".repeat(2100)

        fakeCtx.fakeFs.write(fakeCtx.workDir / "long.txt") { writeUtf8(longLine) }

        val result = tool.execute(args("/work/long.txt"))

        result shouldContain "... (line truncated to 2000 chars)"
        result shouldNotContain "x".repeat(2100)
      }

      test("byte cap produces truncated-by-bytes message") { fakeCtx ->
        val tool = TextReadTool(Dispatchers.IO, fakeCtx.context)
        // Write enough lines to exceed 50 KB: 100 chars per line × 600 lines = ~60 KB
        val line = "a".repeat(99) // 99 chars + newline = 100 bytes per line
        val content = (1..600).joinToString("\n") { line }

        fakeCtx.fakeFs.write(fakeCtx.workDir / "big.txt") { writeUtf8(content) }

        val result = tool.execute(args("/work/big.txt"))

        result shouldContain "Output capped at 50 KB"
        result shouldContain "offset="
      }

      test("empty file returns end-of-file message with 0 lines") { fakeCtx ->
        val tool = TextReadTool(Dispatchers.IO, fakeCtx.context)

        fakeCtx.fakeFs.write(fakeCtx.workDir / "empty.txt") { writeUtf8("") }

        val result = tool.execute(args("/work/empty.txt"))

        result shouldContain "End of file - total 0 lines"
      }

      test("offset out of range throws") { fakeCtx ->
        val tool = TextReadTool(Dispatchers.IO, fakeCtx.context)

        fakeCtx.fakeFs.write(fakeCtx.workDir / "short.txt") { writeUtf8("one\ntwo") }

        val ex = shouldThrow<ToolException.ValidationFailure> { tool.execute(args("/work/short.txt", offset = 10)) }
        ex.message shouldContain "Offset 10 is out of range"
      }

      // ── LimitConfigurable ──────────────────────────────────────────────────────────

      test("withLimits returns a tool with the configured textReadMaxBytes") { fakeCtx ->
        val tool = TextReadTool(Dispatchers.IO, fakeCtx.context)
        val filePath = (fakeCtx.workDir / "test.txt").toString()

        fakeCtx.fakeFs.write(fakeCtx.workDir / "test.txt") {
          writeUtf8("a".repeat(10000))
        }

        val limitedTool = tool.withLimits(ToolLimits(textReadMaxBytes = 100))
        val result = (limitedTool as TextReadTool).execute(args(filePath, offset = 1))

        result shouldContain "Output capped at"
      }
    }
}
