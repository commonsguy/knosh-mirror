package com.commonsware.knosh.tools

import com.commonsware.knosh.common.RuntimeContext
import de.infix.testBalloon.framework.core.testSuite
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import okio.ForwardingFileSystem
import okio.Path

val CreateDirectoryToolTest by testSuite {
  fun args(paths: List<String>) = CreateDirectoryTool.Args(paths = paths)

  testFixture { FakeContext() } closeWith
    { testsSucceeded ->
      if (testsSucceeded) Unit // FakeContext.close() is called by AutoCloseable
    } asParameterForEach
    {
      // ── Basic correctness ─────────────────────────────────────────────────────

      test("single directory is created") { fakeCtx ->
        val tool = CreateDirectoryTool(Dispatchers.IO, fakeCtx.context)
        val target = fakeCtx.workDir / "new-dir"

        tool.execute(args(listOf(target.toString())))

        fakeCtx.fakeFs.metadata(target).isDirectory shouldBe true
      }

      test("multiple directories are all created") { fakeCtx ->
        val tool = CreateDirectoryTool(Dispatchers.IO, fakeCtx.context)
        val dir1 = fakeCtx.workDir / "alpha"
        val dir2 = fakeCtx.workDir / "beta"
        val dir3 = fakeCtx.workDir / "gamma"

        tool.execute(args(listOf(dir1.toString(), dir2.toString(), dir3.toString())))

        fakeCtx.fakeFs.metadata(dir1).isDirectory shouldBe true
        fakeCtx.fakeFs.metadata(dir2).isDirectory shouldBe true
        fakeCtx.fakeFs.metadata(dir3).isDirectory shouldBe true
      }

      test("execute returns the success message") { fakeCtx ->
        val tool = CreateDirectoryTool(Dispatchers.IO, fakeCtx.context)
        val target = fakeCtx.workDir / "new-dir"

        val result = tool.execute(args(listOf(target.toString())))

        result shouldBe "Created 1 directory successfully."
      }

      test("success message uses plural for multiple directories") { fakeCtx ->
        val tool = CreateDirectoryTool(Dispatchers.IO, fakeCtx.context)
        val dir1 = fakeCtx.workDir / "one"
        val dir2 = fakeCtx.workDir / "two"

        val result = tool.execute(args(listOf(dir1.toString(), dir2.toString())))

        result shouldBe "Created 2 directories successfully."
      }

      test("deep path with missing parents creates all intermediate directories") { fakeCtx ->
        val tool = CreateDirectoryTool(Dispatchers.IO, fakeCtx.context)
        val deep = fakeCtx.workDir / "a/b/c/d"

        tool.execute(args(listOf(deep.toString())))

        fakeCtx.fakeFs.metadata(deep).isDirectory shouldBe true
      }

      test("existing directory is treated as success (idempotent)") { fakeCtx ->
        val tool = CreateDirectoryTool(Dispatchers.IO, fakeCtx.context)

        fakeCtx.fakeFs.createDirectories(fakeCtx.workDir / "existing")

        val result = tool.execute(args(listOf((fakeCtx.workDir / "existing").toString())))

        result shouldBe "Created 1 directory successfully."
        fakeCtx.fakeFs.metadata(fakeCtx.workDir / "existing").isDirectory shouldBe true
      }

      // ── Empty input ───────────────────────────────────────────────────────────

      test("empty path list returns an error") { fakeCtx ->
        val tool = CreateDirectoryTool(Dispatchers.IO, fakeCtx.context)
        val result = tool.execute(args(emptyList()))

        result shouldContain "No paths provided"
      }

      // ── Path resolution ───────────────────────────────────────────────────────

      test("relative path is resolved against workingDir") { fakeCtx ->
        val tool = CreateDirectoryTool(Dispatchers.IO, fakeCtx.context)
        val relPath = "relative-test"

        val result = tool.execute(args(listOf(relPath)))

        result shouldBe "Created 1 directory successfully."
        fakeCtx.fakeFs.metadata(fakeCtx.workDir / relPath).isDirectory shouldBe true
      }

      // ── Failure reporting ─────────────────────────────────────────────────────

      test("directory creation failure is reported when an ancestor is a regular file") { fakeCtx ->
        val tool = CreateDirectoryTool(Dispatchers.IO, fakeCtx.context)
        val blocker = fakeCtx.workDir / "blocker"
        val target = fakeCtx.workDir / "blocker/child"

        fakeCtx.fakeFs.write(blocker) { writeUtf8("i am a file") }

        val result = tool.execute(args(listOf(target.toString())))

        result shouldContain "Failed to create"
        result shouldContain "blocker/child"
      }

      // ── SecurityException handling ────────────────────────────────────────────

      test("SecurityException during directory creation is reported with its message") { fakeCtx ->
        val target = fakeCtx.workDir / "guarded"
        val guardedFs =
          object : ForwardingFileSystem(fakeCtx.fakeFs) {
            override fun createDirectory(dir: Path, mustCreate: Boolean) {
              if (dir == target) throw SecurityException("access denied")

              super.createDirectory(dir, mustCreate)
            }
          }
        val tool =
          CreateDirectoryTool(Dispatchers.IO, RuntimeContext(fileSystem = guardedFs, workingDir = fakeCtx.workDir))

        val result = tool.execute(args(listOf(target.toString())))

        result shouldContain "Failed to create"
        result shouldContain "access denied"
      }

      test("SecurityException with a null message falls back to 'permission denied'") { fakeCtx ->
        val target = fakeCtx.workDir / "guarded"
        val guardedFs =
          object : ForwardingFileSystem(fakeCtx.fakeFs) {
            override fun createDirectory(dir: Path, mustCreate: Boolean) {
              if (dir == target) throw SecurityException()

              super.createDirectory(dir, mustCreate)
            }
          }
        val tool =
          CreateDirectoryTool(Dispatchers.IO, RuntimeContext(fileSystem = guardedFs, workingDir = fakeCtx.workDir))

        val result = tool.execute(args(listOf(target.toString())))

        result shouldContain "permission denied"
      }

      test("IOException with a null message falls back to 'unknown error'") { fakeCtx ->
        val target = fakeCtx.workDir / "flaky"
        val flakyFs =
          object : ForwardingFileSystem(fakeCtx.fakeFs) {
            override fun createDirectory(dir: Path, mustCreate: Boolean) {
              if (dir == target) throw IOException()

              super.createDirectory(dir, mustCreate)
            }
          }
        val tool =
          CreateDirectoryTool(Dispatchers.IO, RuntimeContext(fileSystem = flakyFs, workingDir = fakeCtx.workDir))

        val result = tool.execute(args(listOf(target.toString())))

        result shouldContain "unknown error"
      }

      // ── Singular/plural grammar with one success and multiple failures ───────

      test("one success and multiple failures uses singular 'directory' and plural 'directories'") { fakeCtx ->
        val ok = fakeCtx.workDir / "ok"
        val bad1 = fakeCtx.workDir / "bad1"
        val bad2 = fakeCtx.workDir / "bad2"
        val flakyFs =
          object : ForwardingFileSystem(fakeCtx.fakeFs) {
            override fun createDirectory(dir: Path, mustCreate: Boolean) {
              if (dir == bad1 || dir == bad2) throw IOException("boom")

              super.createDirectory(dir, mustCreate)
            }
          }
        val tool =
          CreateDirectoryTool(Dispatchers.IO, RuntimeContext(fileSystem = flakyFs, workingDir = fakeCtx.workDir))

        val result = tool.execute(args(listOf(ok.toString(), bad1.toString(), bad2.toString())))

        result shouldContain "Created 1 directory successfully"
        result shouldContain "Failed to create 2 directories"
      }
    }
}
