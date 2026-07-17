package com.commonsware.knosh.tools

import com.commonsware.knosh.common.RuntimeContext
import de.infix.testBalloon.framework.core.testSuite
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import okio.ForwardingFileSystem
import okio.Path

val DeleteFileToolTest by testSuite {
  fun args(paths: List<String>) = DeleteFileTool.Args(paths = paths)

  testFixture { FakeContext() } closeWith
    { testsSucceeded ->
      if (testsSucceeded) Unit // FakeContext.close() is called by AutoCloseable
    } asParameterForEach
    {
      // ── Basic correctness ─────────────────────────────────────────────────────

      test("single file is deleted") { fakeCtx ->
        val tool = DeleteFileTool(Dispatchers.IO, fakeCtx.context)
        val file = fakeCtx.workDir / "file.txt"

        fakeCtx.fakeFs.write(file) { writeUtf8("content") }

        tool.execute(args(listOf(file.toString())))

        fakeCtx.fakeFs.exists(file) shouldBe false
      }

      test("multiple files are all deleted") { fakeCtx ->
        val tool = DeleteFileTool(Dispatchers.IO, fakeCtx.context)
        val file1 = fakeCtx.workDir / "one.txt"
        val file2 = fakeCtx.workDir / "two.txt"
        val file3 = fakeCtx.workDir / "three.txt"

        fakeCtx.fakeFs.write(file1) { writeUtf8("one") }
        fakeCtx.fakeFs.write(file2) { writeUtf8("two") }
        fakeCtx.fakeFs.write(file3) { writeUtf8("three") }

        tool.execute(args(listOf(file1.toString(), file2.toString(), file3.toString())))

        fakeCtx.fakeFs.exists(file1) shouldBe false
        fakeCtx.fakeFs.exists(file2) shouldBe false
        fakeCtx.fakeFs.exists(file3) shouldBe false
      }

      test("execute returns the success message") { fakeCtx ->
        val tool = DeleteFileTool(Dispatchers.IO, fakeCtx.context)
        val file = fakeCtx.workDir / "file.txt"

        fakeCtx.fakeFs.write(file) { writeUtf8("content") }

        val result = tool.execute(args(listOf(file.toString())))

        result shouldBe "Deleted 1 file(s) successfully."
      }

      // ── Validation phase — entire request rejected ────────────────────────────

      test("non-existent path rejects the request and leaves other files intact") { fakeCtx ->
        val tool = DeleteFileTool(Dispatchers.IO, fakeCtx.context)
        val existing = fakeCtx.workDir / "existing.txt"
        val missing = fakeCtx.workDir / "missing.txt"

        fakeCtx.fakeFs.write(existing) { writeUtf8("content") }

        val result = tool.execute(args(listOf(existing.toString(), missing.toString())))

        result shouldContain "does not exist"
        fakeCtx.fakeFs.exists(existing) shouldBe true
      }

      test("directory path rejects the request and leaves other files intact") { fakeCtx ->
        val tool = DeleteFileTool(Dispatchers.IO, fakeCtx.context)
        val file = fakeCtx.workDir / "file.txt"
        val subdir = fakeCtx.workDir / "subdir"

        fakeCtx.fakeFs.write(file) { writeUtf8("content") }
        fakeCtx.fakeFs.createDirectories(subdir)

        val result = tool.execute(args(listOf(file.toString(), subdir.toString())))

        result shouldContain "is a directory"
        fakeCtx.fakeFs.exists(file) shouldBe true
      }

      test("mixed invalid paths are all reported and no files are deleted") { fakeCtx ->
        val tool = DeleteFileTool(Dispatchers.IO, fakeCtx.context)
        val valid = fakeCtx.workDir / "valid.txt"
        val missing = fakeCtx.workDir / "missing.txt"
        val subdir = fakeCtx.workDir / "subdir"

        fakeCtx.fakeFs.write(valid) { writeUtf8("content") }
        fakeCtx.fakeFs.createDirectories(subdir)

        val result = tool.execute(args(listOf(valid.toString(), missing.toString(), subdir.toString())))

        result shouldContain "does not exist"
        result shouldContain "is a directory"
        fakeCtx.fakeFs.exists(valid) shouldBe true
      }

      test("empty path list returns an error") { fakeCtx ->
        val tool = DeleteFileTool(Dispatchers.IO, fakeCtx.context)
        val result = tool.execute(args(emptyList()))

        result shouldContain "No paths provided"
      }

      // ── Path resolution ───────────────────────────────────────────────────────

      test("relative path is resolved against workingDir") { fakeCtx ->
        val tool = DeleteFileTool(Dispatchers.IO, fakeCtx.context)
        val relPath = "relative-test.txt"
        val absolutePath = fakeCtx.workDir / relPath

        fakeCtx.fakeFs.write(absolutePath) { writeUtf8("content") }

        val result = tool.execute(args(listOf(relPath)))

        result shouldBe "Deleted 1 file(s) successfully."
        fakeCtx.fakeFs.exists(absolutePath) shouldBe false
      }

      // ── Deletion failures ─────────────────────────────────────────────────────

      test("IOException during deletion is reported and other files are still deleted") { fakeCtx ->
        val ok = fakeCtx.workDir / "ok.txt"
        val flaky = fakeCtx.workDir / "flaky.txt"

        fakeCtx.fakeFs.write(ok) { writeUtf8("ok") }
        fakeCtx.fakeFs.write(flaky) { writeUtf8("flaky") }

        val flakyFs =
          object : ForwardingFileSystem(fakeCtx.fakeFs) {
            override fun delete(path: Path, mustExist: Boolean) {
              if (path == flaky) throw IOException("boom")

              super.delete(path, mustExist)
            }
          }
        val tool = DeleteFileTool(Dispatchers.IO, RuntimeContext(fileSystem = flakyFs, workingDir = fakeCtx.workDir))

        val result = tool.execute(args(listOf(ok.toString(), flaky.toString())))

        result shouldContain "Deleted 1 file(s) successfully"
        result shouldContain "Failed to delete 1 file(s)"
        result shouldContain "boom"
        fakeCtx.fakeFs.exists(ok) shouldBe false
        fakeCtx.fakeFs.exists(flaky) shouldBe true
      }

      test("IOException with a null message falls back to 'unknown error'") { fakeCtx ->
        val flaky = fakeCtx.workDir / "flaky.txt"

        fakeCtx.fakeFs.write(flaky) { writeUtf8("flaky") }

        val flakyFs =
          object : ForwardingFileSystem(fakeCtx.fakeFs) {
            override fun delete(path: Path, mustExist: Boolean) {
              if (path == flaky) throw IOException()

              super.delete(path, mustExist)
            }
          }
        val tool = DeleteFileTool(Dispatchers.IO, RuntimeContext(fileSystem = flakyFs, workingDir = fakeCtx.workDir))

        val result = tool.execute(args(listOf(flaky.toString())))

        result shouldContain "unknown error"
      }

      test("SecurityException during deletion is reported with its message") { fakeCtx ->
        val guarded = fakeCtx.workDir / "guarded.txt"

        fakeCtx.fakeFs.write(guarded) { writeUtf8("secret") }

        val guardedFs =
          object : ForwardingFileSystem(fakeCtx.fakeFs) {
            override fun delete(path: Path, mustExist: Boolean) {
              if (path == guarded) throw SecurityException("access denied")

              super.delete(path, mustExist)
            }
          }
        val tool = DeleteFileTool(Dispatchers.IO, RuntimeContext(fileSystem = guardedFs, workingDir = fakeCtx.workDir))

        val result = tool.execute(args(listOf(guarded.toString())))

        result shouldContain "access denied"
      }

      test("SecurityException with a null message falls back to 'permission denied'") { fakeCtx ->
        val guarded = fakeCtx.workDir / "guarded.txt"

        fakeCtx.fakeFs.write(guarded) { writeUtf8("secret") }

        val guardedFs =
          object : ForwardingFileSystem(fakeCtx.fakeFs) {
            override fun delete(path: Path, mustExist: Boolean) {
              if (path == guarded) throw SecurityException()

              super.delete(path, mustExist)
            }
          }
        val tool = DeleteFileTool(Dispatchers.IO, RuntimeContext(fileSystem = guardedFs, workingDir = fakeCtx.workDir))

        val result = tool.execute(args(listOf(guarded.toString())))

        result shouldContain "permission denied"
      }
    }
}
