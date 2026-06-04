package com.commonsware.knosh.tools

import de.infix.testBalloon.framework.core.testSuite
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldMatch
import io.kotest.matchers.string.shouldNotContain
import kotlinx.coroutines.Dispatchers

val FileInfoToolTest by testSuite {
  fun args(paths: List<String>) = FileInfoTool.Args(paths = paths)

  fun args(vararg paths: String) = FileInfoTool.Args(paths = paths.toList())

  testFixture { FakeContext() } closeWith
    { _ ->
      Unit // FakeContext.close() is called by AutoCloseable
    } asParameterForEach
    {
      // ── Existence ─────────────────────────────────────────────────────────────

      test("existing file reports exists: true") { fakeCtx ->
        val tool = FileInfoTool(Dispatchers.Unconfined, fakeCtx.context)
        val file = fakeCtx.workDir / "file.txt"

        fakeCtx.fakeFs.write(file) { writeUtf8("hello") }

        val result = tool.execute(args(file.toString()))

        result shouldContain "exists: true"
      }

      test("non-existent path reports exists: false") { fakeCtx ->
        val tool = FileInfoTool(Dispatchers.Unconfined, fakeCtx.context)
        val missing = fakeCtx.workDir / "missing.txt"

        val result = tool.execute(args(missing.toString()))

        result shouldContain "exists: false"
      }

      test("non-existent path omits size and timestamps") { fakeCtx ->
        val tool = FileInfoTool(Dispatchers.Unconfined, fakeCtx.context)
        val missing = fakeCtx.workDir / "missing.txt"

        val result = tool.execute(args(missing.toString()))

        result shouldNotContain "size:"
        result shouldNotContain "last-modified:"
        result shouldNotContain "created:"
      }

      // ── Size ──────────────────────────────────────────────────────────────────

      test("correct size reported for a regular file") { fakeCtx ->
        val tool = FileInfoTool(Dispatchers.Unconfined, fakeCtx.context)
        val file = fakeCtx.workDir / "file.txt"
        val content = "hello world"

        fakeCtx.fakeFs.write(file) { writeUtf8(content) }

        val result = tool.execute(args(file.toString()))

        result shouldContain "size: ${content.toByteArray().size} bytes"
      }

      test("directory size is reported as 0 bytes") { fakeCtx ->
        val tool = FileInfoTool(Dispatchers.Unconfined, fakeCtx.context)
        val dir = fakeCtx.workDir / "testdir"

        fakeCtx.fakeFs.createDirectories(dir)

        val result = tool.execute(args(dir.toString()))

        result shouldContain "size: 0 bytes"
      }

      // ── Type flags ────────────────────────────────────────────────────────────

      test("regular file reports is-regular-file: true") { fakeCtx ->
        val tool = FileInfoTool(Dispatchers.Unconfined, fakeCtx.context)
        val file = fakeCtx.workDir / "file.txt"

        fakeCtx.fakeFs.write(file) { writeUtf8("content") }

        val result = tool.execute(args(file.toString()))

        result shouldContain "is-regular-file: true"
      }

      test("regular file reports is-directory: false") { fakeCtx ->
        val tool = FileInfoTool(Dispatchers.Unconfined, fakeCtx.context)
        val file = fakeCtx.workDir / "file.txt"

        fakeCtx.fakeFs.write(file) { writeUtf8("content") }

        val result = tool.execute(args(file.toString()))

        result shouldContain "is-directory: false"
      }

      test("regular file reports is-symbolic-link: N/A for FakeFileSystem") { fakeCtx ->
        val tool = FileInfoTool(Dispatchers.Unconfined, fakeCtx.context)
        val file = fakeCtx.workDir / "file.txt"

        fakeCtx.fakeFs.write(file) { writeUtf8("content") }

        val result = tool.execute(args(file.toString()))

        result shouldContain "is-symbolic-link: N/A"
      }

      test("NIO-only fields output N/A for FakeFileSystem-backed path") { fakeCtx ->
        val tool = FileInfoTool(Dispatchers.Unconfined, fakeCtx.context)
        val file = fakeCtx.workDir / "sample.txt"

        fakeCtx.fakeFs.write(file) { writeUtf8("hello") }

        val result = tool.execute(args(file.toString()))

        result shouldContain "created: N/A"
        result shouldContain "is-symbolic-link: N/A"
        result shouldContain "readable: N/A"
        result shouldContain "writable: N/A"
      }

      test("directory reports is-directory: true") { fakeCtx ->
        val tool = FileInfoTool(Dispatchers.Unconfined, fakeCtx.context)
        val dir = fakeCtx.workDir / "testdir"

        fakeCtx.fakeFs.createDirectories(dir)

        val result = tool.execute(args(dir.toString()))

        result shouldContain "is-directory: true"
      }

      test("directory reports is-regular-file: false") { fakeCtx ->
        val tool = FileInfoTool(Dispatchers.Unconfined, fakeCtx.context)
        val dir = fakeCtx.workDir / "testdir"

        fakeCtx.fakeFs.createDirectories(dir)

        val result = tool.execute(args(dir.toString()))

        result shouldContain "is-regular-file: false"
      }

      // ── Timestamps ────────────────────────────────────────────────────────────

      test("last-modified timestamp matches ISO 8601 UTC format") { fakeCtx ->
        val tool = FileInfoTool(Dispatchers.Unconfined, fakeCtx.context)
        val file = fakeCtx.workDir / "file.txt"

        fakeCtx.fakeFs.write(file) { writeUtf8("content") }

        val result = tool.execute(args(file.toString()))

        result shouldMatch Regex("""(?s).*last-modified: \d{4}-\d{2}-\d{2}T\d{2}:\d{2}:\d{2}Z.*""")
      }

      test("created timestamp outputs N/A for FakeFileSystem") { fakeCtx ->
        val tool = FileInfoTool(Dispatchers.Unconfined, fakeCtx.context)
        val file = fakeCtx.workDir / "file.txt"

        fakeCtx.fakeFs.write(file) { writeUtf8("content") }

        val result = tool.execute(args(file.toString()))

        result shouldMatch Regex("""(?s).*created: N/A.*""")
      }

      // ── Permissions ───────────────────────────────────────────────────────────

      test("readable file reports readable: N/A for FakeFileSystem") { fakeCtx ->
        val tool = FileInfoTool(Dispatchers.Unconfined, fakeCtx.context)
        val file = fakeCtx.workDir / "file.txt"

        fakeCtx.fakeFs.write(file) { writeUtf8("content") }

        val result = tool.execute(args(file.toString()))

        result shouldContain "readable: N/A"
      }

      test("writable file reports writable: N/A for FakeFileSystem") { fakeCtx ->
        val tool = FileInfoTool(Dispatchers.Unconfined, fakeCtx.context)
        val file = fakeCtx.workDir / "file.txt"

        fakeCtx.fakeFs.write(file) { writeUtf8("content") }

        val result = tool.execute(args(file.toString()))

        result shouldContain "writable: N/A"
      }

      // ── Multiple paths ────────────────────────────────────────────────────────

      test("multiple paths each appear in output") { fakeCtx ->
        val tool = FileInfoTool(Dispatchers.Unconfined, fakeCtx.context)
        val file1 = fakeCtx.workDir / "one.txt"
        val file2 = fakeCtx.workDir / "two.txt"

        fakeCtx.fakeFs.write(file1) { writeUtf8("one") }
        fakeCtx.fakeFs.write(file2) { writeUtf8("two") }

        val result = tool.execute(args(file1.toString(), file2.toString()))

        result shouldContain file1.toString()
        result shouldContain file2.toString()
      }

      test("mix of existing and missing paths each reported correctly") { fakeCtx ->
        val tool = FileInfoTool(Dispatchers.Unconfined, fakeCtx.context)
        val existing = fakeCtx.workDir / "exists.txt"
        val missing = fakeCtx.workDir / "missing.txt"

        fakeCtx.fakeFs.write(existing) { writeUtf8("hi") }

        val result = tool.execute(args(existing.toString(), missing.toString()))

        result shouldContain "path: $existing"
        result shouldContain "exists: true"
        result shouldContain "path: $missing"
        result shouldContain "exists: false"
      }

      // ── Edge cases ────────────────────────────────────────────────────────────

      test("empty path list returns an error") { fakeCtx ->
        val tool = FileInfoTool(Dispatchers.Unconfined, fakeCtx.context)
        val result = tool.execute(args(emptyList()))

        result shouldBe "No paths provided."
      }

      test("relative path is resolved against context working dir") { fakeCtx ->
        val tool = FileInfoTool(Dispatchers.Unconfined, fakeCtx.context)
        val relativeName = "relative-test.txt"
        val absolutePath = fakeCtx.workDir / relativeName

        fakeCtx.fakeFs.write(absolutePath) { writeUtf8("content") }

        val result = tool.execute(args(relativeName))

        result shouldContain "exists: true"
      }
    }
}
