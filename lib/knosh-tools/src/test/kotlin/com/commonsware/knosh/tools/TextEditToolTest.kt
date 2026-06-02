package com.commonsware.knosh.tools

import de.infix.testBalloon.framework.core.testSuite
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import kotlinx.coroutines.Dispatchers
import okio.buffer

val TextEditToolTest by testSuite {
  fun args(filePath: String, oldString: String, newString: String, replaceAll: Boolean = false) =
    TextEditTool.Args(filePath = filePath, oldString = oldString, newString = newString, replaceAll = replaceAll)

  testFixture { FakeContext() } closeWith
    { testsSucceeded ->
      if (testsSucceeded) Unit // FakeContext.close() is called by AutoCloseable
    } asParameterForEach
    {
      // ── Basic correctness ─────────────────────────────────────────────────────

      test("single occurrence is replaced in the file") { fakeCtx ->
        val tool = TextEditTool(Dispatchers.IO, fakeCtx.context)
        val file = fakeCtx.workDir / "test.txt"

        fakeCtx.fakeFs.write(file) { writeUtf8("hello world") }

        tool.execute(args(file.toString(), "hello", "goodbye"))

        fakeCtx.fakeFs.source(file).buffer().use { it.readUtf8() } shouldBe "goodbye world"
      }

      test("execute returns the success message") { fakeCtx ->
        val tool = TextEditTool(Dispatchers.IO, fakeCtx.context)
        val file = fakeCtx.workDir / "test.txt"

        fakeCtx.fakeFs.write(file) { writeUtf8("hello world") }

        val result = tool.execute(args(file.toString(), "hello", "goodbye"))

        result shouldBe "Edited file successfully."
      }

      test("multiline oldString is replaced") { fakeCtx ->
        val tool = TextEditTool(Dispatchers.IO, fakeCtx.context)
        val file = fakeCtx.workDir / "test.txt"

        fakeCtx.fakeFs.write(file) { writeUtf8("line one\nline two\nline three\nline four") }

        tool.execute(args(file.toString(), "line two\nline three", "replaced two\nreplaced three"))

        fakeCtx.fakeFs.source(file).buffer().use { it.readUtf8() } shouldBe
          "line one\nreplaced two\nreplaced three\nline four"
      }

      test("empty newString removes the matched substring") { fakeCtx ->
        val tool = TextEditTool(Dispatchers.IO, fakeCtx.context)
        val file = fakeCtx.workDir / "test.txt"

        fakeCtx.fakeFs.write(file) { writeUtf8("keep this to delete keep that") }

        tool.execute(args(file.toString(), "to delete ", ""))

        fakeCtx.fakeFs.source(file).buffer().use { it.readUtf8() } shouldBe "keep this keep that"
      }

      test("unicode content round-trips correctly") { fakeCtx ->
        val tool = TextEditTool(Dispatchers.IO, fakeCtx.context)
        val file = fakeCtx.workDir / "unicode.txt"

        fakeCtx.fakeFs.write(file) { writeUtf8("こんにちは 🌍 Ünïcödé") }

        tool.execute(args(file.toString(), "🌍", "🌎"))

        fakeCtx.fakeFs.source(file).buffer().use { it.readUtf8() } shouldBe "こんにちは 🌎 Ünïcödé"
      }

      // ── oldString is empty (create / overwrite) ───────────────────────────────

      test("empty oldString creates a new file with newString content") { fakeCtx ->
        val tool = TextEditTool(Dispatchers.IO, fakeCtx.context)
        val file = fakeCtx.workDir / "new.txt"

        tool.execute(args(file.toString(), "", "created content"))

        fakeCtx.fakeFs.source(file).buffer().use { it.readUtf8() } shouldBe "created content"
      }

      test("empty oldString creates missing parent directories") { fakeCtx ->
        val tool = TextEditTool(Dispatchers.IO, fakeCtx.context)
        val file = fakeCtx.workDir / "a/b/c/new.txt"

        tool.execute(args(file.toString(), "", "deep content"))

        fakeCtx.fakeFs.source(file).buffer().use { it.readUtf8() } shouldBe "deep content"
      }

      test("empty oldString overwrites an existing file") { fakeCtx ->
        val tool = TextEditTool(Dispatchers.IO, fakeCtx.context)
        val file = fakeCtx.workDir / "existing.txt"

        fakeCtx.fakeFs.write(file) { writeUtf8("original") }

        tool.execute(args(file.toString(), "", "overwritten"))

        fakeCtx.fakeFs.source(file).buffer().use { it.readUtf8() } shouldBe "overwritten"
      }

      // ── Validation and fast failure ───────────────────────────────────────────

      test("oldString equal to newString returns an error") { fakeCtx ->
        val tool = TextEditTool(Dispatchers.IO, fakeCtx.context)
        val file = fakeCtx.workDir / "test.txt"

        fakeCtx.fakeFs.write(file) { writeUtf8("content") }

        val result = tool.execute(args(file.toString(), "content", "content"))

        result shouldContain "same"
      }

      test("non-existent file path returns an error") { fakeCtx ->
        val tool = TextEditTool(Dispatchers.IO, fakeCtx.context)
        val file = fakeCtx.workDir / "missing.txt"

        val result = tool.execute(args(file.toString(), "anything", "replacement"))

        result shouldContain "does not exist"
      }

      test("path pointing to a directory returns an error") { fakeCtx ->
        val tool = TextEditTool(Dispatchers.IO, fakeCtx.context)
        val dir = fakeCtx.workDir / "subdir"

        fakeCtx.fakeFs.createDirectories(dir)

        val result = tool.execute(args(dir.toString(), "anything", "replacement"))

        result shouldContain "directory"
      }

      test("no exact match returns an error") { fakeCtx ->
        val tool = TextEditTool(Dispatchers.IO, fakeCtx.context)
        val file = fakeCtx.workDir / "test.txt"

        fakeCtx.fakeFs.write(file) { writeUtf8("hello world") }

        val result = tool.execute(args(file.toString(), "goodbye", "farewell"))

        result shouldContain "not found"
      }

      test("near-miss with trailing space does not match") { fakeCtx ->
        val tool = TextEditTool(Dispatchers.IO, fakeCtx.context)
        val file = fakeCtx.workDir / "test.txt"

        fakeCtx.fakeFs.write(file) { writeUtf8("hello world") }

        val result = tool.execute(args(file.toString(), "hello world ", "goodbye world"))

        result shouldContain "not found"
      }

      // ── Multiple occurrences ──────────────────────────────────────────────────

      test("two occurrences with replaceAll=false returns an error with the count") { fakeCtx ->
        val tool = TextEditTool(Dispatchers.IO, fakeCtx.context)
        val file = fakeCtx.workDir / "test.txt"

        fakeCtx.fakeFs.write(file) { writeUtf8("foo bar foo") }

        val result = tool.execute(args(file.toString(), "foo", "baz", replaceAll = false))

        result shouldContain "2"
        result shouldContain "matches"
      }

      test("two occurrences with replaceAll=true replaces both") { fakeCtx ->
        val tool = TextEditTool(Dispatchers.IO, fakeCtx.context)
        val file = fakeCtx.workDir / "test.txt"

        fakeCtx.fakeFs.write(file) { writeUtf8("foo bar foo") }

        tool.execute(args(file.toString(), "foo", "baz", replaceAll = true))

        fakeCtx.fakeFs.source(file).buffer().use { it.readUtf8() } shouldBe "baz bar baz"
      }

      test("single occurrence with replaceAll=true succeeds") { fakeCtx ->
        val tool = TextEditTool(Dispatchers.IO, fakeCtx.context)
        val file = fakeCtx.workDir / "test.txt"

        fakeCtx.fakeFs.write(file) { writeUtf8("hello world") }

        tool.execute(args(file.toString(), "hello", "goodbye", replaceAll = true))

        fakeCtx.fakeFs.source(file).buffer().use { it.readUtf8() } shouldBe "goodbye world"
      }

      // ── Line ending handling ──────────────────────────────────────────────────

      test("CRLF file matched with LF oldString succeeds and preserves CRLF") { fakeCtx ->
        val tool = TextEditTool(Dispatchers.IO, fakeCtx.context)
        val file = fakeCtx.workDir / "crlf.txt"

        fakeCtx.fakeFs.write(file) { writeUtf8("hello\r\nworld") }

        val result = tool.execute(args(file.toString(), "hello\nworld", "goodbye\nworld"))
        val written = fakeCtx.fakeFs.source(file).buffer().use { it.readUtf8() }

        result shouldBe "Edited file successfully."
        written shouldBe "goodbye\r\nworld"
      }

      test("LF file matched with LF oldString succeeds") { fakeCtx ->
        val tool = TextEditTool(Dispatchers.IO, fakeCtx.context)
        val file = fakeCtx.workDir / "lf.txt"

        fakeCtx.fakeFs.write(file) { writeUtf8("hello\nworld") }

        tool.execute(args(file.toString(), "hello\nworld", "goodbye\nworld"))

        fakeCtx.fakeFs.source(file).buffer().use { it.readUtf8() } shouldBe "goodbye\nworld"
      }

      // ── Path resolution ───────────────────────────────────────────────────────

      test("relative path is resolved against workingDir") { fakeCtx ->
        val tool = TextEditTool(Dispatchers.IO, fakeCtx.context)
        val relPath = "relative-test.txt"
        val expectedPath = fakeCtx.workDir / relPath

        fakeCtx.fakeFs.write(expectedPath) { writeUtf8("hello world") }

        val result = tool.execute(args(relPath, "hello", "goodbye"))

        result shouldBe "Edited file successfully."
        fakeCtx.fakeFs.source(expectedPath).buffer().use { it.readUtf8() } shouldBe "goodbye world"
      }
    }
}
