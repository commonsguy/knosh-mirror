package com.commonsware.knosh.tools

import ai.koog.agents.core.tools.ToolException
import de.infix.testBalloon.framework.core.testSuite
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.Dispatchers

val GlobToolTest by testSuite {
  fun args(pattern: String, path: String? = null) = GlobTool.Args(pattern = pattern, path = path)

  testFixture { FakeContext() } closeWith
    { _ ->
      Unit // FakeContext.close() is called by AutoCloseable
    } asParameterForEach
    {
      // ── Pattern matching ─────────────────────────────────────────────────────────

      test("simple pattern matches files at root level by extension") { fakeCtx ->
        val tool = GlobTool(Dispatchers.Unconfined, fakeCtx.context)
        val root = fakeCtx.workDir / "simple-pattern"

        fakeCtx.fakeFs.createDirectories(root)
        fakeCtx.fakeFs.write(root / "a.kt") { writeUtf8("") }
        fakeCtx.fakeFs.write(root / "b.kt") { writeUtf8("") }
        fakeCtx.fakeFs.write(root / "c.txt") { writeUtf8("") }

        val result = tool.execute(args("*.kt", root.toString()))

        result shouldContain (root / "a.kt").toString()
        result shouldContain (root / "b.kt").toString()
        result shouldNotContain (root / "c.txt").toString()
      }

      test("recursive glob matches files in subdirectories") { fakeCtx ->
        val tool = GlobTool(Dispatchers.Unconfined, fakeCtx.context)
        val root = fakeCtx.workDir / "recursive-glob"

        fakeCtx.fakeFs.createDirectories(root)
        fakeCtx.fakeFs.createDirectories(root / "src" / "sub")
        fakeCtx.fakeFs.write(root / "src" / "Foo.kt") { writeUtf8("") }
        fakeCtx.fakeFs.write(root / "src" / "sub" / "Bar.kt") { writeUtf8("") }

        val result = tool.execute(args("**/*.kt", root.toString()))

        result shouldContain (root / "src" / "Foo.kt").toString()
        result shouldContain (root / "src" / "sub" / "Bar.kt").toString()
      }

      test("non-recursive pattern does not match files in subdirectories") { fakeCtx ->
        val tool = GlobTool(Dispatchers.Unconfined, fakeCtx.context)
        val root = fakeCtx.workDir / "non-recursive"

        fakeCtx.fakeFs.createDirectories(root / "src")
        fakeCtx.fakeFs.write(root / "Foo.kt") { writeUtf8("") }
        fakeCtx.fakeFs.write(root / "src" / "Bar.kt") { writeUtf8("") }

        val result = tool.execute(args("*.kt", root.toString()))

        result shouldContain (root / "Foo.kt").toString()
        result shouldNotContain (root / "src" / "Bar.kt").toString()
      }

      // ── No matches ───────────────────────────────────────────────────────────────

      test("pattern with no matches returns 'No files found'") { fakeCtx ->
        val tool = GlobTool(Dispatchers.Unconfined, fakeCtx.context)
        val root = fakeCtx.workDir / "no-matches"

        fakeCtx.fakeFs.createDirectories(root)
        fakeCtx.fakeFs.write(root / "Foo.kt") { writeUtf8("") }
        fakeCtx.fakeFs.write(root / "Bar.kt") { writeUtf8("") }

        val result = tool.execute(args("*.json", root.toString()))

        result shouldBe "No files found"
      }

      // ── Sort order ────────────────────────────────────────────────────────────────

      test("results are sorted with most recently modified file first") { fakeCtx ->
        val tool = GlobTool(Dispatchers.Unconfined, fakeCtx.context)
        val root = fakeCtx.workDir / "sort-test"

        fakeCtx.fakeFs.createDirectories(root)

        fakeCtx.fakeFs.write(root / "older.kt") { writeUtf8("") }
        fakeCtx.clock.advance(1.seconds)
        fakeCtx.fakeFs.write(root / "newer.kt") { writeUtf8("") }

        val result = tool.execute(args("*.kt", root.toString()))
        val lines = result.lines().filter { it.isNotBlank() }

        lines[0] shouldContain "newer.kt"
        lines[1] shouldContain "older.kt"
      }

      // ── Truncation ───────────────────────────────────────────────────────────────

      test("results are truncated at 100 with note appended") { fakeCtx ->
        val tool = GlobTool(Dispatchers.Unconfined, fakeCtx.context)
        val root = fakeCtx.workDir / "truncation-test"

        fakeCtx.fakeFs.createDirectories(root)

        for (i in 1..101) {
          fakeCtx.fakeFs.write(root / "file$i.kt") { writeUtf8("") }
        }

        val result = tool.execute(args("*.kt", root.toString()))

        result.lines().count { it.endsWith(".kt") } shouldBe 100
        result shouldContain "Results are truncated"
      }

      // ── path argument ─────────────────────────────────────────────────────────────

      test("explicit path argument scopes search to that subdirectory") { fakeCtx ->
        val tool = GlobTool(Dispatchers.Unconfined, fakeCtx.context)
        val root = fakeCtx.workDir / "scoped-search"

        fakeCtx.fakeFs.createDirectories(root / "src" / "sub")
        fakeCtx.fakeFs.createDirectories(root / "other" / "sub")
        fakeCtx.fakeFs.write(root / "src" / "sub" / "Foo.kt") { writeUtf8("") }
        fakeCtx.fakeFs.write(root / "other" / "sub" / "Bar.kt") { writeUtf8("") }

        val result = tool.execute(args("**/*.kt", (root / "src").toString()))

        result shouldContain (root / "src" / "sub" / "Foo.kt").toString()
        result shouldNotContain (root / "other" / "sub" / "Bar.kt").toString()
      }

      test("relative path argument is resolved against working directory") { fakeCtx ->
        val tool = GlobTool(Dispatchers.Unconfined, fakeCtx.context)
        val subDir = fakeCtx.workDir / "my-project"

        fakeCtx.fakeFs.createDirectories(subDir)

        val result = tool.execute(args("*.nonexistent_ext_xyz", "my-project"))

        result shouldBe "No files found"
      }

      test("null path defaults to working directory without error") { fakeCtx ->
        val tool = GlobTool(Dispatchers.Unconfined, fakeCtx.context)

        val result = tool.execute(args("*.this_extension_does_not_exist_xyz"))

        result shouldBe "No files found"
      }

      // ── Input validation ──────────────────────────────────────────────────────────

      test("non-existent path throws") { fakeCtx ->
        val tool = GlobTool(Dispatchers.Unconfined, fakeCtx.context)

        shouldThrow<ToolException.ValidationFailure> {
          tool.execute(args("**/*.kt", "/nonexistent/path/knosh-xyz-123"))
        }
      }

      test("path pointing to a file instead of a directory throws") { fakeCtx ->
        val tool = GlobTool(Dispatchers.Unconfined, fakeCtx.context)
        val root = fakeCtx.workDir / "file-test"

        fakeCtx.fakeFs.createDirectories(root)
        fakeCtx.fakeFs.write(root / "Foo.kt") { writeUtf8("") }

        shouldThrow<ToolException.ValidationFailure> { tool.execute(args("**/*.kt", (root / "Foo.kt").toString())) }
      }

      // ── Directories excluded ──────────────────────────────────────────────────────

      test("directories are excluded even when their name matches the pattern") { fakeCtx ->
        val tool = GlobTool(Dispatchers.Unconfined, fakeCtx.context)
        val root = fakeCtx.workDir / "dir-exclusion"

        fakeCtx.fakeFs.createDirectories(root / "foo.kt")
        fakeCtx.fakeFs.write(root / "bar.kt") { writeUtf8("") }

        val result = tool.execute(args("*.kt", root.toString()))

        result shouldContain (root / "bar.kt").toString()
        result shouldNotContain (root / "foo.kt").toString()
      }

      // ── LimitConfigurable ────────────────────────────────────────────────────────────

      test("withLimits returns a tool with the configured globMaxFiles") { fakeCtx ->
        val tool = GlobTool(Dispatchers.Unconfined, fakeCtx.context)
        val root = fakeCtx.workDir / "limit-test"

        fakeCtx.fakeFs.createDirectories(root)

        for (i in 1..5) {
          fakeCtx.fakeFs.write(root / "file$i.kt") { writeUtf8("") }
        }

        val limitedTool = tool.withLimits(ToolLimits(globMaxFiles = 2))
        val result = (limitedTool as GlobTool).execute(args("*.kt", root.toString()))

        result.lines().count { it.endsWith(".kt") } shouldBe 2
        result shouldContain "Results are truncated"
      }
    }
}
