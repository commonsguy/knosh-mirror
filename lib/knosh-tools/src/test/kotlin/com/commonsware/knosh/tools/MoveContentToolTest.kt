package com.commonsware.knosh.tools

import de.infix.testBalloon.framework.core.testSuite
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import kotlinx.coroutines.Dispatchers
import okio.buffer

val MoveContentToolTest by testSuite {
  fun args(sourcePath: String, destinationPath: String) =
    MoveContentTool.Args(sourcePath = sourcePath, destinationPath = destinationPath)

  testFixture { FakeContext() } closeWith
    { testsSucceeded ->
      if (testsSucceeded) Unit // FakeContext.close() is called by AutoCloseable
    } asParameterForEach
    {
      // ── Basic correctness — files ─────────────────────────────────────────────

      test("file is renamed in the same directory") { fakeCtx ->
        val tool = MoveContentTool(Dispatchers.IO, fakeCtx.context)
        val source = fakeCtx.workDir / "a.txt"
        val destination = fakeCtx.workDir / "b.txt"

        fakeCtx.fakeFs.write(source) { writeUtf8("content") }

        tool.execute(args(source.toString(), destination.toString()))

        fakeCtx.fakeFs.exists(source) shouldBe false
        fakeCtx.fakeFs.exists(destination) shouldBe true
      }

      test("file is moved to a different directory") { fakeCtx ->
        val tool = MoveContentTool(Dispatchers.IO, fakeCtx.context)
        val dir1 = fakeCtx.workDir / "dir1"
        val dir2 = fakeCtx.workDir / "dir2"
        val source = dir1 / "file.txt"
        val destination = dir2 / "file.txt"

        fakeCtx.fakeFs.createDirectories(dir1)
        fakeCtx.fakeFs.createDirectories(dir2)
        fakeCtx.fakeFs.write(source) { writeUtf8("content") }

        tool.execute(args(source.toString(), destination.toString()))

        fakeCtx.fakeFs.exists(source) shouldBe false
        fakeCtx.fakeFs.exists(destination) shouldBe true
      }

      test("execute returns the success message") { fakeCtx ->
        val tool = MoveContentTool(Dispatchers.IO, fakeCtx.context)
        val source = fakeCtx.workDir / "a.txt"
        val destination = fakeCtx.workDir / "b.txt"

        fakeCtx.fakeFs.write(source) { writeUtf8("content") }

        val result = tool.execute(args(source.toString(), destination.toString()))

        result shouldBe "Moved successfully."
      }

      test("file content is preserved after move") { fakeCtx ->
        val tool = MoveContentTool(Dispatchers.IO, fakeCtx.context)
        val source = fakeCtx.workDir / "source.txt"
        val destination = fakeCtx.workDir / "destination.txt"

        fakeCtx.fakeFs.write(source) { writeUtf8("preserved content") }

        tool.execute(args(source.toString(), destination.toString()))

        fakeCtx.fakeFs.source(destination).buffer().use { it.readUtf8() } shouldBe "preserved content"
      }

      // ── Basic correctness — directories ───────────────────────────────────────

      test("directory is renamed in the same parent") { fakeCtx ->
        val tool = MoveContentTool(Dispatchers.IO, fakeCtx.context)
        val source = fakeCtx.workDir / "old"
        val destination = fakeCtx.workDir / "new"

        fakeCtx.fakeFs.createDirectories(source)
        fakeCtx.fakeFs.write(source / "file.txt") { writeUtf8("content") }

        tool.execute(args(source.toString(), destination.toString()))

        fakeCtx.fakeFs.exists(source) shouldBe false
        fakeCtx.fakeFs.exists(destination / "file.txt") shouldBe true
      }

      test("directory is moved to a different parent") { fakeCtx ->
        val tool = MoveContentTool(Dispatchers.IO, fakeCtx.context)
        val src = fakeCtx.workDir / "src"
        val dst = fakeCtx.workDir / "dst"
        val source = src / "sub"
        val destination = dst / "sub"

        fakeCtx.fakeFs.createDirectories(source)
        fakeCtx.fakeFs.createDirectories(dst)
        fakeCtx.fakeFs.write(source / "file.txt") { writeUtf8("content") }

        tool.execute(args(source.toString(), destination.toString()))

        fakeCtx.fakeFs.exists(source) shouldBe false
        fakeCtx.fakeFs.exists(destination / "file.txt") shouldBe true
      }

      // ── Destination parent creation ───────────────────────────────────────────

      test("missing destination parent directory is created automatically") { fakeCtx ->
        val tool = MoveContentTool(Dispatchers.IO, fakeCtx.context)
        val source = fakeCtx.workDir / "source.txt"
        val destination = fakeCtx.workDir / "newdir/destination.txt"

        fakeCtx.fakeFs.write(source) { writeUtf8("content") }

        val result = tool.execute(args(source.toString(), destination.toString()))

        result shouldBe "Moved successfully."
        fakeCtx.fakeFs.exists(destination) shouldBe true
      }

      test("missing nested destination parent directories are created automatically") { fakeCtx ->
        val tool = MoveContentTool(Dispatchers.IO, fakeCtx.context)
        val source = fakeCtx.workDir / "source.txt"
        val destination = fakeCtx.workDir / "a/b/c/destination.txt"

        fakeCtx.fakeFs.write(source) { writeUtf8("content") }

        val result = tool.execute(args(source.toString(), destination.toString()))

        result shouldBe "Moved successfully."
        fakeCtx.fakeFs.exists(destination) shouldBe true
      }

      // ── Error conditions ──────────────────────────────────────────────────────

      test("non-existent source returns an error") { fakeCtx ->
        val tool = MoveContentTool(Dispatchers.IO, fakeCtx.context)
        val source = fakeCtx.workDir / "missing.txt"
        val destination = fakeCtx.workDir / "destination.txt"

        val result = tool.execute(args(source.toString(), destination.toString()))

        result shouldContain "does not exist"
      }

      test("existing destination returns an error") { fakeCtx ->
        val tool = MoveContentTool(Dispatchers.IO, fakeCtx.context)
        val source = fakeCtx.workDir / "source.txt"
        val destination = fakeCtx.workDir / "destination.txt"

        fakeCtx.fakeFs.write(source) { writeUtf8("source content") }
        fakeCtx.fakeFs.write(destination) { writeUtf8("existing content") }

        val result = tool.execute(args(source.toString(), destination.toString()))

        result shouldContain "already exists"
      }

      test("same source and destination returns an error") { fakeCtx ->
        val tool = MoveContentTool(Dispatchers.IO, fakeCtx.context)
        val source = fakeCtx.workDir / "file.txt"

        fakeCtx.fakeFs.write(source) { writeUtf8("content") }

        val result = tool.execute(args(source.toString(), source.toString()))

        result shouldContain "same path"
      }

      // ── Path resolution ───────────────────────────────────────────────────────

      test("relative source path is resolved against workingDir") { fakeCtx ->
        val tool = MoveContentTool(Dispatchers.IO, fakeCtx.context)
        val destination = fakeCtx.workDir / "destination.txt"
        val relPath = "relative-source.txt"
        val source = fakeCtx.workDir / relPath

        fakeCtx.fakeFs.write(source) { writeUtf8("content") }

        val result = tool.execute(args(relPath, destination.toString()))

        result shouldBe "Moved successfully."
        fakeCtx.fakeFs.exists(source) shouldBe false
        fakeCtx.fakeFs.exists(destination) shouldBe true
      }

      test("relative destination path is resolved against workingDir") { fakeCtx ->
        val tool = MoveContentTool(Dispatchers.IO, fakeCtx.context)
        val source = fakeCtx.workDir / "source.txt"
        val relPath = "relative-destination.txt"
        val destination = fakeCtx.workDir / relPath

        fakeCtx.fakeFs.write(source) { writeUtf8("content") }

        val result = tool.execute(args(source.toString(), relPath))

        result shouldBe "Moved successfully."
        fakeCtx.fakeFs.exists(destination) shouldBe true
      }

      // ── Destination parent creation failure ───────────────────────────────────

      test("destination parent that collides with a regular file returns an error") { fakeCtx ->
        val tool = MoveContentTool(Dispatchers.IO, fakeCtx.context)
        val source = fakeCtx.workDir / "source.txt"
        val blocker = fakeCtx.workDir / "blocker"
        val destination = fakeCtx.workDir / "blocker/sub/dest.txt"

        fakeCtx.fakeFs.write(source) { writeUtf8("content") }
        fakeCtx.fakeFs.write(blocker) { writeUtf8("i am a file") }

        val result = tool.execute(args(source.toString(), destination.toString()))

        result shouldContain "Could not create destination directory"
      }
    }
}
