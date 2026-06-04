package com.commonsware.knosh.tools

import de.infix.testBalloon.framework.core.testSuite
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.Dispatchers
import okio.buffer

val TextWriteToolTest by testSuite {
  fun args(filePath: String, content: String) = TextWriteTool.Args(content = content, filePath = filePath)

  testFixture { FakeContext() } closeWith
    { testsSucceeded ->
      if (testsSucceeded) Unit // FakeContext.close() is called by AutoCloseable
    } asParameterForEach
    {
      test("writing to a new path creates the file with correct content") { fakeCtx ->
        val tool = TextWriteTool(Dispatchers.IO, fakeCtx.context)
        val file = fakeCtx.workDir / "output.txt"

        tool.execute(args(file.toString(), "hello world"))

        fakeCtx.fakeFs.source(file).buffer().use { it.readUtf8() } shouldBe "hello world"
      }

      test("execute returns the success message") { fakeCtx ->
        val tool = TextWriteTool(Dispatchers.IO, fakeCtx.context)
        val file = fakeCtx.workDir / "output.txt"

        val result = tool.execute(args(file.toString(), "content"))

        result shouldBe "Wrote file successfully."
      }

      test("writing to an existing file overwrites its content") { fakeCtx ->
        val tool = TextWriteTool(Dispatchers.IO, fakeCtx.context)
        val file = fakeCtx.workDir / "output.txt"

        fakeCtx.fakeFs.write(file) { writeUtf8("original content") }

        tool.execute(args(file.toString(), "new content"))

        fakeCtx.fakeFs.source(file).buffer().use { it.readUtf8() } shouldBe "new content"
      }

      test("writing creates missing parent directories") { fakeCtx ->
        val tool = TextWriteTool(Dispatchers.IO, fakeCtx.context)
        val file = fakeCtx.workDir / "a/b/c/output.txt"

        tool.execute(args(file.toString(), "deep content"))

        fakeCtx.fakeFs.source(file).buffer().use { it.readUtf8() } shouldBe "deep content"
      }

      test("writing empty content produces an empty file") { fakeCtx ->
        val tool = TextWriteTool(Dispatchers.IO, fakeCtx.context)
        val file = fakeCtx.workDir / "empty.txt"

        tool.execute(args(file.toString(), ""))

        fakeCtx.fakeFs.source(file).buffer().use { it.readUtf8() } shouldBe ""
      }

      test("unicode content round-trips correctly") { fakeCtx ->
        val tool = TextWriteTool(Dispatchers.IO, fakeCtx.context)
        val file = fakeCtx.workDir / "unicode.txt"
        val content = "こんにちは 🌍 Ünïcödé"

        tool.execute(args(file.toString(), content))

        fakeCtx.fakeFs.source(file).buffer().use { it.readUtf8() } shouldBe content
      }

      test("relative path is resolved against workingDir") { fakeCtx ->
        val tool = TextWriteTool(Dispatchers.IO, fakeCtx.context)
        val relPath = "relative-test.txt"
        val expectedPath = fakeCtx.workDir / relPath

        tool.execute(args(relPath, "content"))

        fakeCtx.fakeFs.source(expectedPath).buffer().use { it.readUtf8() } shouldBe "content"
      }
    }
}
