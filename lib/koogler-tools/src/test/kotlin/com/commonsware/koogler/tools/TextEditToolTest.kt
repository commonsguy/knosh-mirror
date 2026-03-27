package com.commonsware.koogler.tools

import de.infix.testBalloon.framework.core.testSuite
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import kotlin.io.path.readText
import kotlinx.coroutines.Dispatchers

val TextEditToolTest by testSuite {
  val tool = TextEditTool(Dispatchers.IO)

  fun args(filePath: String, oldString: String, newString: String, replaceAll: Boolean = false) =
    TextEditTool.Args(filePath = filePath, oldString = oldString, newString = newString, replaceAll = replaceAll)

  testFixture { TempDirRegistry() } closeWith
    { testsSucceeded ->
      if (testsSucceeded) deleteAll()
    } asParameterForEach
    {
      // ── Basic correctness ─────────────────────────────────────────────────────

      test("single occurrence is replaced in the file") { registry ->
        val dir = registry.create("edit-tool-test")
        val file = dir.resolve("test.txt")

        Files.writeString(file, "hello world", StandardCharsets.UTF_8)

        tool.execute(args(file.toString(), "hello", "goodbye"))

        file.readText() shouldBe "goodbye world"
      }

      test("execute returns the success message") { registry ->
        val dir = registry.create("edit-tool-test")
        val file = dir.resolve("test.txt")

        Files.writeString(file, "hello world", StandardCharsets.UTF_8)

        val result = tool.execute(args(file.toString(), "hello", "goodbye"))

        result shouldBe "Edited file successfully."
      }

      test("multiline oldString is replaced") { registry ->
        val dir = registry.create("edit-tool-test")
        val file = dir.resolve("test.txt")

        Files.writeString(file, "line one\nline two\nline three\nline four", StandardCharsets.UTF_8)

        tool.execute(args(file.toString(), "line two\nline three", "replaced two\nreplaced three"))

        file.readText() shouldBe "line one\nreplaced two\nreplaced three\nline four"
      }

      test("empty newString removes the matched substring") { registry ->
        val dir = registry.create("edit-tool-test")
        val file = dir.resolve("test.txt")

        Files.writeString(file, "keep this to delete keep that", StandardCharsets.UTF_8)

        tool.execute(args(file.toString(), "to delete ", ""))

        file.readText() shouldBe "keep this keep that"
      }

      test("unicode content round-trips correctly") { registry ->
        val dir = registry.create("edit-tool-test")
        val file = dir.resolve("unicode.txt")

        Files.writeString(file, "こんにちは 🌍 Ünïcödé", StandardCharsets.UTF_8)

        tool.execute(args(file.toString(), "🌍", "🌎"))

        file.readText(Charsets.UTF_8) shouldBe "こんにちは 🌎 Ünïcödé"
      }

      // ── oldString is empty (create / overwrite) ───────────────────────────────

      test("empty oldString creates a new file with newString content") { registry ->
        val dir = registry.create("edit-tool-test")
        val file = dir.resolve("new.txt")

        tool.execute(args(file.toString(), "", "created content"))

        file.readText() shouldBe "created content"
      }

      test("empty oldString creates missing parent directories") { registry ->
        val dir = registry.create("edit-tool-test")
        val file = dir.resolve("a/b/c/new.txt")

        tool.execute(args(file.toString(), "", "deep content"))

        file.readText() shouldBe "deep content"
      }

      test("empty oldString overwrites an existing file") { registry ->
        val dir = registry.create("edit-tool-test")
        val file = dir.resolve("existing.txt")

        Files.writeString(file, "original", StandardCharsets.UTF_8)

        tool.execute(args(file.toString(), "", "overwritten"))

        file.readText() shouldBe "overwritten"
      }

      // ── Validation and fast failure ───────────────────────────────────────────

      test("oldString equal to newString returns an error") { registry ->
        val dir = registry.create("edit-tool-test")
        val file = dir.resolve("test.txt")

        Files.writeString(file, "content", StandardCharsets.UTF_8)

        val result = tool.execute(args(file.toString(), "content", "content"))

        result shouldContain "same"
      }

      test("non-existent file path returns an error") { registry ->
        val dir = registry.create("edit-tool-test")
        val file = dir.resolve("missing.txt")

        val result = tool.execute(args(file.toString(), "anything", "replacement"))

        result shouldContain "does not exist"
      }

      test("path pointing to a directory returns an error") { registry ->
        val dir = registry.create("edit-tool-test")

        val result = tool.execute(args(dir.toString(), "anything", "replacement"))

        result shouldContain "directory"
      }

      test("no exact match returns an error") { registry ->
        val dir = registry.create("edit-tool-test")
        val file = dir.resolve("test.txt")

        Files.writeString(file, "hello world", StandardCharsets.UTF_8)

        val result = tool.execute(args(file.toString(), "goodbye", "farewell"))

        result shouldContain "not found"
      }

      test("near-miss with trailing space does not match") { registry ->
        val dir = registry.create("edit-tool-test")
        val file = dir.resolve("test.txt")

        Files.writeString(file, "hello world", StandardCharsets.UTF_8)

        val result = tool.execute(args(file.toString(), "hello world ", "goodbye world"))

        result shouldContain "not found"
      }

      // ── Multiple occurrences ──────────────────────────────────────────────────

      test("two occurrences with replaceAll=false returns an error with the count") { registry ->
        val dir = registry.create("edit-tool-test")
        val file = dir.resolve("test.txt")

        Files.writeString(file, "foo bar foo", StandardCharsets.UTF_8)

        val result = tool.execute(args(file.toString(), "foo", "baz", replaceAll = false))

        result shouldContain "2"
        result shouldContain "matches"
      }

      test("two occurrences with replaceAll=true replaces both") { registry ->
        val dir = registry.create("edit-tool-test")
        val file = dir.resolve("test.txt")

        Files.writeString(file, "foo bar foo", StandardCharsets.UTF_8)

        tool.execute(args(file.toString(), "foo", "baz", replaceAll = true))

        file.readText() shouldBe "baz bar baz"
      }

      test("single occurrence with replaceAll=true succeeds") { registry ->
        val dir = registry.create("edit-tool-test")
        val file = dir.resolve("test.txt")

        Files.writeString(file, "hello world", StandardCharsets.UTF_8)

        tool.execute(args(file.toString(), "hello", "goodbye", replaceAll = true))

        file.readText() shouldBe "goodbye world"
      }

      // ── Line ending handling ──────────────────────────────────────────────────

      test("CRLF file matched with LF oldString succeeds and preserves CRLF") { registry ->
        val dir = registry.create("edit-tool-test")
        val file = dir.resolve("crlf.txt")

        Files.write(file, "hello\r\nworld".toByteArray(StandardCharsets.UTF_8))

        val result = tool.execute(args(file.toString(), "hello\nworld", "goodbye\nworld"))
        val written = String(Files.readAllBytes(file), StandardCharsets.UTF_8)

        result shouldBe "Edited file successfully."
        written shouldBe "goodbye\r\nworld"
      }

      test("LF file matched with LF oldString succeeds") { registry ->
        val dir = registry.create("edit-tool-test")
        val file = dir.resolve("lf.txt")

        Files.writeString(file, "hello\nworld", StandardCharsets.UTF_8)

        tool.execute(args(file.toString(), "hello\nworld", "goodbye\nworld"))

        file.readText() shouldBe "goodbye\nworld"
      }

      // ── Path resolution ───────────────────────────────────────────────────────

      test("relative path is resolved against user.dir") { _ ->
        val fileName = "relative-edit-tool-test-$$$.txt"
        val absolutePath = java.nio.file.Path.of(System.getProperty("user.dir")).resolve(fileName)

        Files.writeString(absolutePath, "hello world", StandardCharsets.UTF_8)

        val result = tool.execute(args(fileName, "hello", "goodbye"))

        result shouldBe "Edited file successfully."
        absolutePath.readText() shouldBe "goodbye world"
        absolutePath.toFile().delete()
      }
    }
}
