package com.commonsware.koogler.tools

import de.infix.testBalloon.framework.core.testSuite
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import kotlin.io.path.readText
import kotlinx.coroutines.Dispatchers

val TextWriteToolTest by testSuite {
  val tool = TextWriteTool(Dispatchers.IO)

  fun args(filePath: String, content: String) = TextWriteTool.Args(content = content, filePath = filePath)

  testFixture { TempDirRegistry() } closeWith
    { testsSucceeded ->
      if (testsSucceeded) deleteAll()
    } asParameterForEach
    {
      test("writing to a new path creates the file with correct content") { registry ->
        val dir = registry.create("write-tool-test")
        val file = dir.resolve("output.txt")

        tool.execute(args(file.toString(), "hello world"))

        file.readText() shouldBe "hello world"
      }

      test("execute returns the success message") { registry ->
        val dir = registry.create("write-tool-test")
        val file = dir.resolve("output.txt")

        val result = tool.execute(args(file.toString(), "content"))

        result shouldBe "Wrote file successfully."
      }

      test("writing to an existing file overwrites its content") { registry ->
        val dir = registry.create("write-tool-test")
        val file = dir.resolve("output.txt")
        Files.writeString(file, "original content", StandardCharsets.UTF_8)

        tool.execute(args(file.toString(), "new content"))

        file.readText() shouldBe "new content"
      }

      test("writing creates missing parent directories") { registry ->
        val dir = registry.create("write-tool-test")
        val file = dir.resolve("a/b/c/output.txt")

        tool.execute(args(file.toString(), "deep content"))

        file.readText() shouldBe "deep content"
      }

      test("writing empty content produces an empty file") { registry ->
        val dir = registry.create("write-tool-test")
        val file = dir.resolve("empty.txt")

        tool.execute(args(file.toString(), ""))

        file.readText() shouldBe ""
      }

      test("unicode content round-trips correctly") { registry ->
        val dir = registry.create("write-tool-test")
        val file = dir.resolve("unicode.txt")
        val content = "こんにちは 🌍 Ünïcödé"

        tool.execute(args(file.toString(), content))

        file.readText(Charsets.UTF_8) shouldBe content
      }

      test("relative path is resolved without throwing") { _ ->
        val result = tool.execute(args("relative-write-tool-test-$$$.txt", "x"))

        result shouldContain "successfully"
        // clean up the file that was created in the working directory
        java.nio.file.Path.of(System.getProperty("user.dir"))
          .resolve("relative-write-tool-test-$$$.txt")
          .toFile()
          .delete()
      }
    }
}
