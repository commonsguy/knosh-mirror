package com.commonsware.knosh.tools

import de.infix.testBalloon.framework.core.testSuite
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import kotlinx.coroutines.Dispatchers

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
    }
}
