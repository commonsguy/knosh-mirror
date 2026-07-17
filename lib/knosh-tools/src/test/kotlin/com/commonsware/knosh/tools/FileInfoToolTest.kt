package com.commonsware.knosh.tools

import com.commonsware.knosh.common.RuntimeContext
import de.infix.testBalloon.framework.core.testSuite
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldMatch
import io.kotest.matchers.string.shouldNotContain
import java.io.IOException
import java.nio.file.Files
import kotlinx.coroutines.Dispatchers
import okio.FileSystem
import okio.ForwardingFileSystem
import okio.Path
import okio.Path.Companion.toPath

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

      // ── Null metadata fields ──────────────────────────────────────────────────

      test("regular file with null size and null lastModifiedAtMillis reports 0 bytes and unknown") { fakeCtx ->
        val file = fakeCtx.workDir / "no-metadata.txt"

        fakeCtx.fakeFs.write(file) { writeUtf8("content") }

        val strippedFs =
          object : ForwardingFileSystem(fakeCtx.fakeFs) {
            override fun metadataOrNull(path: Path): okio.FileMetadata? =
              super.metadataOrNull(path)?.let {
                if (path == file) it.copy(size = null, lastModifiedAtMillis = null) else it
              }
          }
        val context = RuntimeContext(fileSystem = strippedFs, workingDir = fakeCtx.workDir)
        val tool = FileInfoTool(Dispatchers.Unconfined, context)

        val result = tool.execute(args(file.toString()))

        result shouldContain "size: 0 bytes"
        result shouldContain "last-modified: unknown"
      }
    }

  // ── Real NIO attributes ─────────────────────────────────────────────────────

  test("regular file on the real filesystem reports real NIO attributes") {
    val dir = Files.createTempDirectory("knosh-file-info-test")

    try {
      val file = dir.resolve("real.txt")
      Files.writeString(file, "content")

      val context = RuntimeContext(fileSystem = FileSystem.SYSTEM, workingDir = dir.toString().toPath())
      val tool = FileInfoTool(Dispatchers.Unconfined, context)

      val result = tool.execute(FileInfoTool.Args(paths = listOf(file.toString())))

      result shouldNotContain "created: N/A"
      result shouldContain "is-directory: false"
      result shouldContain "is-regular-file: true"
      result shouldContain "is-symbolic-link: false"
      result shouldContain "readable: true"
      result shouldContain "writable: true"
    } finally {
      Files.deleteIfExists(dir.resolve("real.txt"))
      Files.deleteIfExists(dir)
    }
  }

  // ── IOException on metadata read ──────────────────────────────────────────

  test("metadata read failure after existence check succeeds reports the error message") {
    val fs = okio.fakefilesystem.FakeFileSystem()
    val workDir = "/work".toPath()
    val file = workDir / "flaky.txt"

    fs.createDirectories(workDir)
    fs.write(file) { writeUtf8("content") }

    var metadataCalls = 0
    val flakyFs =
      object : ForwardingFileSystem(fs) {
        override fun metadataOrNull(path: Path): okio.FileMetadata? {
          if (path == file) {
            metadataCalls++
            if (metadataCalls > 1) throw IOException("synthetic metadata failure")
          }

          return super.metadataOrNull(path)
        }
      }
    val context = RuntimeContext(fileSystem = flakyFs, workingDir = workDir)
    val tool = FileInfoTool(Dispatchers.Unconfined, context)

    val result = tool.execute(FileInfoTool.Args(paths = listOf(file.toString())))

    result shouldContain "error: could not read attributes: synthetic metadata failure"
  }

  test("metadata read failure with a null message falls back to 'unknown error'") {
    val fs = okio.fakefilesystem.FakeFileSystem()
    val workDir = "/work".toPath()
    val file = workDir / "flaky.txt"

    fs.createDirectories(workDir)
    fs.write(file) { writeUtf8("content") }

    var metadataCalls = 0
    val flakyFs =
      object : ForwardingFileSystem(fs) {
        override fun metadataOrNull(path: Path): okio.FileMetadata? {
          if (path == file) {
            metadataCalls++
            if (metadataCalls > 1) throw IOException()
          }

          return super.metadataOrNull(path)
        }
      }
    val context = RuntimeContext(fileSystem = flakyFs, workingDir = workDir)
    val tool = FileInfoTool(Dispatchers.Unconfined, context)

    val result = tool.execute(FileInfoTool.Args(paths = listOf(file.toString())))

    result shouldContain "error: could not read attributes: unknown error"
  }
}
