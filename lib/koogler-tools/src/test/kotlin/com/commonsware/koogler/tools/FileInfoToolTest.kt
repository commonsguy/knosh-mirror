package com.commonsware.koogler.tools

import de.infix.testBalloon.framework.core.testSuite
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldMatch
import io.kotest.matchers.string.shouldNotContain
import java.nio.file.Files
import java.nio.file.Path
import kotlinx.coroutines.Dispatchers

val FileInfoToolTest by testSuite {
  val tool = FileInfoTool(Dispatchers.IO)

  fun args(paths: List<String>) = FileInfoTool.Args(paths = paths)

  fun args(vararg paths: String) = FileInfoTool.Args(paths = paths.toList())

  testFixture { TempDirRegistry() } closeWith
    { testsSucceeded ->
      if (testsSucceeded) deleteAll()
    } asParameterForEach
    {
      // ── Existence ─────────────────────────────────────────────────────────────

      test("existing file reports exists: true") { registry ->
        val file = registry.create("file-info-tool-test").resolve("file.txt")
        Files.writeString(file, "hello")

        val result = tool.execute(args(file.toString()))

        result shouldContain "exists: true"
      }

      test("non-existent path reports exists: false") { registry ->
        val missing = registry.create("file-info-tool-test").resolve("missing.txt")

        val result = tool.execute(args(missing.toString()))

        result shouldContain "exists: false"
      }

      test("non-existent path omits size and timestamps") { registry ->
        val missing = registry.create("file-info-tool-test").resolve("missing.txt")

        val result = tool.execute(args(missing.toString()))

        result shouldNotContain "size:"
        result shouldNotContain "last-modified:"
        result shouldNotContain "created:"
      }

      // ── Size ──────────────────────────────────────────────────────────────────

      test("correct size reported for a regular file") { registry ->
        val file = registry.create("file-info-tool-test").resolve("file.txt")
        val content = "hello world"
        Files.writeString(file, content)

        val result = tool.execute(args(file.toString()))

        result shouldContain "size: ${content.toByteArray().size} bytes"
      }

      test("directory size is reported as 0 bytes") { registry ->
        val dir = registry.create("file-info-tool-test")

        val result = tool.execute(args(dir.toString()))

        result shouldContain "size: 0 bytes"
      }

      // ── Type flags ────────────────────────────────────────────────────────────

      test("regular file reports is-regular-file: true") { registry ->
        val file = registry.create("file-info-tool-test").resolve("file.txt")
        Files.writeString(file, "content")

        val result = tool.execute(args(file.toString()))

        result shouldContain "is-regular-file: true"
      }

      test("regular file reports is-directory: false") { registry ->
        val file = registry.create("file-info-tool-test").resolve("file.txt")
        Files.writeString(file, "content")

        val result = tool.execute(args(file.toString()))

        result shouldContain "is-directory: false"
      }

      test("regular file reports is-symbolic-link: false") { registry ->
        val file = registry.create("file-info-tool-test").resolve("file.txt")
        Files.writeString(file, "content")

        val result = tool.execute(args(file.toString()))

        result shouldContain "is-symbolic-link: false"
      }

      test("directory reports is-directory: true") { registry ->
        val dir = registry.create("file-info-tool-test")

        val result = tool.execute(args(dir.toString()))

        result shouldContain "is-directory: true"
      }

      test("directory reports is-regular-file: false") { registry ->
        val dir = registry.create("file-info-tool-test")

        val result = tool.execute(args(dir.toString()))

        result shouldContain "is-regular-file: false"
      }

      // ── Timestamps ────────────────────────────────────────────────────────────

      test("last-modified timestamp matches ISO 8601 UTC format") { registry ->
        val file = registry.create("file-info-tool-test").resolve("file.txt")
        Files.writeString(file, "content")

        val result = tool.execute(args(file.toString()))

        result shouldMatch Regex("""(?s).*last-modified: \d{4}-\d{2}-\d{2}T\d{2}:\d{2}:\d{2}Z.*""")
      }

      test("created timestamp matches ISO 8601 UTC format") { registry ->
        val file = registry.create("file-info-tool-test").resolve("file.txt")
        Files.writeString(file, "content")

        val result = tool.execute(args(file.toString()))

        result shouldMatch Regex("""(?s).*created: \d{4}-\d{2}-\d{2}T\d{2}:\d{2}:\d{2}Z.*""")
      }

      // ── Permissions ───────────────────────────────────────────────────────────

      test("readable file reports readable: true") { registry ->
        val file = registry.create("file-info-tool-test").resolve("file.txt")
        Files.writeString(file, "content")

        val result = tool.execute(args(file.toString()))

        result shouldContain "readable: true"
      }

      test("writable file reports writable: true") { registry ->
        val file = registry.create("file-info-tool-test").resolve("file.txt")
        Files.writeString(file, "content")

        val result = tool.execute(args(file.toString()))

        result shouldContain "writable: true"
      }

      test("unreadable file reports readable: false") { registry ->
        val file = registry.create("file-info-tool-test").resolve("file.txt")
        Files.writeString(file, "content")
        file.toFile().setReadable(false)

        val result = tool.execute(args(file.toString()))

        file.toFile().setReadable(true)

        result shouldContain "readable: false"
      }

      test("read-only file reports writable: false") { registry ->
        val file = registry.create("file-info-tool-test").resolve("file.txt")
        Files.writeString(file, "content")
        file.toFile().setWritable(false)

        val result = tool.execute(args(file.toString()))

        file.toFile().setWritable(true)

        result shouldContain "writable: false"
      }

      // ── Multiple paths ────────────────────────────────────────────────────────

      test("multiple paths each appear in output") { registry ->
        val dir = registry.create("file-info-tool-test")
        val file1 = dir.resolve("one.txt").also { Files.writeString(it, "one") }
        val file2 = dir.resolve("two.txt").also { Files.writeString(it, "two") }

        val result = tool.execute(args(file1.toString(), file2.toString()))

        result shouldContain file1.toString()
        result shouldContain file2.toString()
      }

      test("mix of existing and missing paths each reported correctly") { registry ->
        val dir = registry.create("file-info-tool-test")
        val existing = dir.resolve("exists.txt").also { Files.writeString(it, "hi") }
        val missing = dir.resolve("missing.txt")

        val result = tool.execute(args(existing.toString(), missing.toString()))

        result shouldContain "path: $existing"
        result shouldContain "exists: true"
        result shouldContain "path: $missing"
        result shouldContain "exists: false"
      }

      // ── Edge cases ────────────────────────────────────────────────────────────

      test("empty path list returns an error") { _ ->
        val result = tool.execute(args(emptyList()))

        result shouldBe "No paths provided."
      }

      test("relative path is resolved against user.dir") { _ ->
        val relativeName = "relative-file-info-tool-test-$$$.txt"
        val absolutePath = Path.of(System.getProperty("user.dir")).resolve(relativeName)
        Files.writeString(absolutePath, "content")

        try {
          val result = tool.execute(args(relativeName))

          result shouldContain "exists: true"
        } finally {
          Files.deleteIfExists(absolutePath)
        }
      }
    }
}
