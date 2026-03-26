package com.commonsware.koogler.tools

import de.infix.testBalloon.framework.core.testSuite
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.FileTime
import kotlinx.coroutines.Dispatchers

val GlobToolTest by testSuite {
  val tool = GlobTool(Dispatchers.IO)

  fun makeTempTree(vararg relativePaths: String): Path {
    val root = Files.createTempDirectory("koogler-glob-test")

    for (rel in relativePaths) {
      val file = root.resolve(rel)

      Files.createDirectories(file.parent)
      Files.writeString(file, "")
    }

    return root
  }

  fun args(pattern: String, path: String? = null) = GlobTool.Args(pattern = pattern, path = path)

  // ── Pattern matching ─────────────────────────────────────────────────────────

  test("simple pattern matches files at root level by extension") {
    val root = makeTempTree("a.kt", "b.kt", "c.txt")

    val result = tool.execute(args("*.kt", root.toString()))

    result shouldContain root.resolve("a.kt").toString()
    result shouldContain root.resolve("b.kt").toString()
    result shouldNotContain root.resolve("c.txt").toString()
  }

  test("recursive glob matches files in subdirectories") {
    val root = makeTempTree("src/Foo.kt", "src/sub/Bar.kt")

    val result = tool.execute(args("**/*.kt", root.toString()))

    result shouldContain root.resolve("src/Foo.kt").toString()
    result shouldContain root.resolve("src/sub/Bar.kt").toString()
  }

  test("non-recursive pattern does not match files in subdirectories") {
    val root = makeTempTree("Foo.kt", "src/Bar.kt")

    val result = tool.execute(args("*.kt", root.toString()))

    result shouldContain root.resolve("Foo.kt").toString()
    result shouldNotContain root.resolve("src/Bar.kt").toString()
  }

  // ── No matches ───────────────────────────────────────────────────────────────

  test("pattern with no matches returns 'No files found'") {
    val root = makeTempTree("Foo.kt", "Bar.kt")

    val result = tool.execute(args("*.json", root.toString()))

    result shouldBe "No files found"
  }

  // ── Sort order ────────────────────────────────────────────────────────────────

  test("results are sorted with most recently modified file first") {
    val root = makeTempTree("older.kt", "newer.kt")
    val olderPath = root.resolve("older.kt")
    val newerPath = root.resolve("newer.kt")

    Files.setLastModifiedTime(olderPath, FileTime.fromMillis(1000L))
    Files.setLastModifiedTime(newerPath, FileTime.fromMillis(2000L))

    val result = tool.execute(args("*.kt", root.toString()))
    val lines = result.lines()

    lines[0] shouldContain "newer.kt"
    lines[1] shouldContain "older.kt"
  }

  // ── Truncation ───────────────────────────────────────────────────────────────

  test("results are truncated at 100 with note appended") {
    val fileNames = (1..101).map { "file$it.kt" }.toTypedArray()
    val root = makeTempTree(*fileNames)

    val result = tool.execute(args("*.kt", root.toString()))

    result.lines().count { it.endsWith(".kt") } shouldBe 100
    result shouldContain "Results are truncated"
  }

  // ── path argument ─────────────────────────────────────────────────────────────

  test("explicit path argument scopes search to that subdirectory") {
    val root = makeTempTree("src/sub/Foo.kt", "other/sub/Bar.kt")

    val result = tool.execute(args("**/*.kt", root.resolve("src").toString()))

    result shouldContain root.resolve("src/sub/Foo.kt").toString()
    result shouldNotContain root.resolve("other/sub/Bar.kt").toString()
  }

  test("relative path argument is resolved against current working directory") {
    val cwd = Path.of(System.getProperty("user.dir"))
    val root = Files.createTempDirectory(cwd, "koogler-glob-rel-")

    val result = tool.execute(args("*.nonexistent_ext_xyz", root.fileName.toString()))

    result shouldBe "No files found"
  }

  test("null path defaults to current working directory without error") {
    val result = tool.execute(args("*.this_extension_does_not_exist_xyz"))

    result shouldBe "No files found"
  }

  // ── Input validation ──────────────────────────────────────────────────────────

  test("non-existent path throws") {
    shouldThrow<IllegalArgumentException> { tool.execute(args("**/*.kt", "/nonexistent/path/koogler-xyz-123")) }
  }

  test("path pointing to a file instead of a directory throws") {
    val root = makeTempTree("Foo.kt")

    shouldThrow<IllegalArgumentException> { tool.execute(args("**/*.kt", root.resolve("Foo.kt").toString())) }
  }

  // ── Directories excluded ──────────────────────────────────────────────────────

  test("directories are excluded even when their name matches the pattern") {
    val root = makeTempTree("bar.kt")

    Files.createDirectory(root.resolve("foo.kt"))

    val result = tool.execute(args("*.kt", root.toString()))

    result shouldContain root.resolve("bar.kt").toString()
    result shouldNotContain root.resolve("foo.kt").toString()
  }
}
