package com.commonsware.knosh.tools

import ai.koog.agents.core.tools.ToolException
import com.commonsware.knosh.common.RuntimeContext
import de.infix.testBalloon.framework.core.testSuite
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.Dispatchers
import okio.ForwardingFileSystem
import okio.Path

val GrepToolTest by testSuite {
  fun args(pattern: String, path: String? = null, include: String? = null) =
    GrepTool.Args(pattern = pattern, path = path, include = include)

  testFixture { FakeContext() } closeWith
    { _ ->
      Unit // FakeContext.close() is called by AutoCloseable
    } asParameterForEach
    {
      // ── Basic matching ────────────────────────────────────────────────────────

      test("single matching line returns file path, line number, and line text") { fakeCtx ->
        val tool = GrepTool(Dispatchers.Unconfined, fakeCtx.context)
        val root = fakeCtx.workDir / "single-match"
        fakeCtx.fakeFs.createDirectories(root)
        fakeCtx.fakeFs.write(root / "file.txt") { writeUtf8("hello world\nno match here\n") }

        val result = tool.execute(args("hello", root.toString()))

        result shouldContain (root / "file.txt").toString()
        result shouldContain "Line 1"
        result shouldContain "hello world"
      }

      test("multiple matches in one file are all returned") { fakeCtx ->
        val tool = GrepTool(Dispatchers.Unconfined, fakeCtx.context)
        val root = fakeCtx.workDir / "multiple-matches"
        fakeCtx.fakeFs.createDirectories(root)
        fakeCtx.fakeFs.write(root / "file.txt") { writeUtf8("match one\nskip\nmatch two\nmatch three\n") }

        val result = tool.execute(args("match", root.toString()))

        result shouldContain "Line 1"
        result shouldContain "match one"
        result shouldContain "Line 3"
        result shouldContain "match two"
        result shouldContain "Line 4"
        result shouldContain "match three"
      }

      test("matches across multiple files are all returned") { fakeCtx ->
        val tool = GrepTool(Dispatchers.Unconfined, fakeCtx.context)
        val root = fakeCtx.workDir / "multi-file-match"
        fakeCtx.fakeFs.createDirectories(root)
        fakeCtx.fakeFs.write(root / "a.txt") { writeUtf8("alpha match\n") }
        fakeCtx.fakeFs.write(root / "b.txt") { writeUtf8("beta match\n") }

        val result = tool.execute(args("match", root.toString()))

        result shouldContain (root / "a.txt").toString()
        result shouldContain "alpha match"
        result shouldContain (root / "b.txt").toString()
        result shouldContain "beta match"
      }

      // ── No matches ───────────────────────────────────────────────────────────

      test("no matches returns 'No matches found'") { fakeCtx ->
        val tool = GrepTool(Dispatchers.Unconfined, fakeCtx.context)
        val root = fakeCtx.workDir / "no-matches"
        fakeCtx.fakeFs.createDirectories(root)
        fakeCtx.fakeFs.write(root / "file.txt") { writeUtf8("no hit here\n") }

        val result = tool.execute(args("xyz_not_present", root.toString()))

        result shouldBe "No matches found"
      }

      // ── Sort order ────────────────────────────────────────────────────────

      test("results are sorted with most recently modified file first") { fakeCtx ->
        val tool = GrepTool(Dispatchers.Unconfined, fakeCtx.context)
        val root = fakeCtx.workDir / "sort-test"

        fakeCtx.fakeFs.createDirectories(root)

        fakeCtx.fakeFs.write(root / "older.txt") { writeUtf8("target line\n") }
        fakeCtx.clock.advance(1.seconds)
        fakeCtx.fakeFs.write(root / "newer.txt") { writeUtf8("target line\n") }

        val result = tool.execute(args("target", root.toString()))

        (result.indexOf("newer.txt") < result.indexOf("older.txt")) shouldBe true
      }

      // ── Truncation ────────────────────────────────────────────────────────

      test("results are truncated at 100 with note appended") { fakeCtx ->
        val tool = GrepTool(Dispatchers.Unconfined, fakeCtx.context)
        val root = fakeCtx.workDir / "truncation-test"

        fakeCtx.fakeFs.createDirectories(root)

        val content = (1..101).joinToString("\n") { "matching line $it" } + "\n"

        fakeCtx.fakeFs.write(root / "file.txt") { writeUtf8(content) }

        val result = tool.execute(args("matching line", root.toString()))

        result.lines().count { it.trimStart().startsWith("Line ") } shouldBe 100
        result shouldContain "Results truncated"
      }

      // ── include glob filter ───────────────────────────────────────────────────

      test("include glob restricts which files are searched") { fakeCtx ->
        val tool = GrepTool(Dispatchers.Unconfined, fakeCtx.context)
        val root = fakeCtx.workDir / "include-filter"

        fakeCtx.fakeFs.createDirectories(root)
        fakeCtx.fakeFs.write(root / "source.kt") { writeUtf8("target match\n") }
        fakeCtx.fakeFs.write(root / "notes.txt") { writeUtf8("target match\n") }

        val result = tool.execute(args("target", root.toString(), include = "*.kt"))

        result shouldContain (root / "source.kt").toString()
        result shouldNotContain (root / "notes.txt").toString()
      }

      test("null include searches all files") { fakeCtx ->
        val tool = GrepTool(Dispatchers.Unconfined, fakeCtx.context)
        val root = fakeCtx.workDir / "include-all"

        fakeCtx.fakeFs.createDirectories(root)
        fakeCtx.fakeFs.write(root / "source.kt") { writeUtf8("target match\n") }
        fakeCtx.fakeFs.write(root / "notes.txt") { writeUtf8("target match\n") }

        val result = tool.execute(args("target", root.toString()))

        result shouldContain (root / "source.kt").toString()
        result shouldContain (root / "notes.txt").toString()
      }

      // ── path argument ─────────────────────────────────────────────────────────

      test("explicit path argument scopes search to that subdirectory") { fakeCtx ->
        val tool = GrepTool(Dispatchers.Unconfined, fakeCtx.context)
        val root = fakeCtx.workDir / "scoped-search"

        fakeCtx.fakeFs.createDirectories(root / "src" / "sub")
        fakeCtx.fakeFs.createDirectories(root / "other" / "sub")
        fakeCtx.fakeFs.write(root / "src" / "sub" / "Foo.kt") { writeUtf8("target match\n") }
        fakeCtx.fakeFs.write(root / "other" / "sub" / "Bar.kt") { writeUtf8("target match\n") }

        val result = tool.execute(args("target", (root / "src").toString()))

        result shouldContain (root / "src" / "sub" / "Foo.kt").toString()
        result shouldNotContain (root / "other" / "sub" / "Bar.kt").toString()
      }

      // ── Input validation ──────────────────────────────────────────────────

      test("invalid regex pattern throws") { fakeCtx ->
        val tool = GrepTool(Dispatchers.Unconfined, fakeCtx.context)
        val root = fakeCtx.workDir / "invalid-regex"

        fakeCtx.fakeFs.createDirectories(root)
        fakeCtx.fakeFs.write(root / "file.txt") { writeUtf8("content\n") }

        shouldThrow<ToolException.ValidationFailure> { tool.execute(args("[invalid", root.toString())) }
      }

      test("non-existent path throws") { fakeCtx ->
        val tool = GrepTool(Dispatchers.Unconfined, fakeCtx.context)

        shouldThrow<ToolException.ValidationFailure> {
          tool.execute(args("pattern", "/nonexistent/path/knosh-grep-xyz"))
        }
      }

      test("path pointing to a file instead of a directory throws") { fakeCtx ->
        val tool = GrepTool(Dispatchers.Unconfined, fakeCtx.context)
        val root = fakeCtx.workDir / "file-test"

        fakeCtx.fakeFs.createDirectories(root)
        fakeCtx.fakeFs.write(root / "file.txt") { writeUtf8("content\n") }

        shouldThrow<ToolException.ValidationFailure> { tool.execute(args("pattern", (root / "file.txt").toString())) }
      }

      // ── Binary / unreadable files ──────────────────────────────────────────────

      test("binary files are silently skipped") { fakeCtx ->
        val tool = GrepTool(Dispatchers.Unconfined, fakeCtx.context)
        val root = fakeCtx.workDir / "binary-skip"

        fakeCtx.fakeFs.createDirectories(root)

        fakeCtx.fakeFs.write(root / "data.bin") {
          write(byteArrayOf(0xFF.toByte(), 0xFE.toByte(), 0x00.toByte(), 0x01.toByte()))
        }
        fakeCtx.fakeFs.write(root / "text.txt") { writeUtf8("target match\n") }

        val result = tool.execute(args("target", root.toString()))

        result shouldContain (root / "text.txt").toString()
        result shouldNotContain (root / "data.bin").toString()
      }

      // ── Line truncation ───────────────────────────────────────────────────────

      test("very long matching lines are truncated to 2000 chars with ellipsis appended") { fakeCtx ->
        val tool = GrepTool(Dispatchers.Unconfined, fakeCtx.context)
        val root = fakeCtx.workDir / "long-line"

        fakeCtx.fakeFs.createDirectories(root)

        val longLine = "match " + "x".repeat(3000)

        fakeCtx.fakeFs.write(root / "file.txt") { writeUtf8("$longLine\n") }

        val result = tool.execute(args("match", root.toString()))

        val lineText = result.lines().first { it.trimStart().startsWith("Line ") }.substringAfter(": ")

        lineText.endsWith("...") shouldBe true
        lineText.length shouldBe 2003
      }

      // ── LimitConfigurable ──────────────────────────────────────────────────────────

      // ── Missing modification time ─────────────────────────────────────────────

      test("a file with no reported modification time still matches, defaulting mtime to 0") { fakeCtx ->
        val root = fakeCtx.workDir / "grep-null-mtime"

        fakeCtx.fakeFs.createDirectories(root)
        fakeCtx.fakeFs.write(root / "f.txt") { writeUtf8("hit\n") }

        val noMtimeFs =
          object : ForwardingFileSystem(fakeCtx.fakeFs) {
            override fun metadataOrNull(path: Path): okio.FileMetadata? =
              super.metadataOrNull(path)?.let {
                if (path == root / "f.txt") it.copy(lastModifiedAtMillis = null) else it
              }
          }
        val context = RuntimeContext(fileSystem = noMtimeFs, workingDir = fakeCtx.workDir)
        val tool = GrepTool(Dispatchers.Unconfined, context)

        val result = tool.execute(args("hit", root.toString()))

        result shouldContain "hit"
      }

      test("withLimits returns a tool with the configured grepMaxMatches") { fakeCtx ->
        val tool = GrepTool(Dispatchers.Unconfined, fakeCtx.context)
        val root = fakeCtx.workDir / "limit-test"

        fakeCtx.fakeFs.createDirectories(root)
        fakeCtx.fakeFs.write(root / "f.txt") { writeUtf8("hit\nhit\nhit\nhit\n") }

        val limitedTool = tool.withLimits(ToolLimits(grepMaxMatches = 2))
        val result = (limitedTool as GrepTool).execute(args("hit", root.toString()))

        result shouldContain "Found 2 matches"
        result shouldContain "showing first 2 matches"
      }
    }
}
