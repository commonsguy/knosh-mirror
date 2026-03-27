package com.commonsware.koogler.tools

import de.infix.testBalloon.framework.core.testSuite
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import kotlin.io.path.exists
import kotlinx.coroutines.Dispatchers

val DeleteFileToolTest by testSuite {
  val tool = DeleteFileTool(Dispatchers.IO)

  fun args(paths: List<String>) = DeleteFileTool.Args(paths = paths)

  testFixture { TempDirRegistry() } closeWith
    { testsSucceeded ->
      if (testsSucceeded) deleteAll()
    } asParameterForEach
    {
      // ── Basic correctness ─────────────────────────────────────────────────────

      test("single file is deleted") { registry ->
        val dir = registry.create("delete-tool-test")
        val file = dir.resolve("file.txt")

        Files.writeString(file, "content", StandardCharsets.UTF_8)

        tool.execute(args(listOf(file.toString())))

        file.exists() shouldBe false
      }

      test("multiple files are all deleted") { registry ->
        val dir = registry.create("delete-tool-test")
        val file1 = dir.resolve("one.txt")
        val file2 = dir.resolve("two.txt")
        val file3 = dir.resolve("three.txt")

        Files.writeString(file1, "one", StandardCharsets.UTF_8)
        Files.writeString(file2, "two", StandardCharsets.UTF_8)
        Files.writeString(file3, "three", StandardCharsets.UTF_8)

        tool.execute(args(listOf(file1.toString(), file2.toString(), file3.toString())))

        file1.exists() shouldBe false
        file2.exists() shouldBe false
        file3.exists() shouldBe false
      }

      test("execute returns the success message") { registry ->
        val dir = registry.create("delete-tool-test")
        val file = dir.resolve("file.txt")

        Files.writeString(file, "content", StandardCharsets.UTF_8)

        val result = tool.execute(args(listOf(file.toString())))

        result shouldBe "Deleted 1 file(s) successfully."
      }

      // ── Validation phase — entire request rejected ────────────────────────────

      test("non-existent path rejects the request and leaves other files intact") { registry ->
        val dir = registry.create("delete-tool-test")
        val existing = dir.resolve("existing.txt")
        val missing = dir.resolve("missing.txt")

        Files.writeString(existing, "content", StandardCharsets.UTF_8)

        val result = tool.execute(args(listOf(existing.toString(), missing.toString())))

        result shouldContain "does not exist"
        existing.exists() shouldBe true
      }

      test("directory path rejects the request and leaves other files intact") { registry ->
        val dir = registry.create("delete-tool-test")
        val file = dir.resolve("file.txt")
        val subdir = Files.createDirectory(dir.resolve("subdir"))

        Files.writeString(file, "content", StandardCharsets.UTF_8)

        val result = tool.execute(args(listOf(file.toString(), subdir.toString())))

        result shouldContain "is a directory"
        file.exists() shouldBe true
      }

      test("mixed invalid paths are all reported and no files are deleted") { registry ->
        val dir = registry.create("delete-tool-test")
        val valid = dir.resolve("valid.txt")
        val missing = dir.resolve("missing.txt")
        val subdir = Files.createDirectory(dir.resolve("subdir"))

        Files.writeString(valid, "content", StandardCharsets.UTF_8)

        val result = tool.execute(args(listOf(valid.toString(), missing.toString(), subdir.toString())))

        result shouldContain "does not exist"
        result shouldContain "is a directory"
        valid.exists() shouldBe true
      }

      test("empty path list returns an error") { _ ->
        val result = tool.execute(args(emptyList()))

        result shouldContain "No paths provided"
      }

      // ── Deletion phase — partial failures ─────────────────────────────────────

      test("undeletable file is reported and other files are still deleted") { registry ->
        val dirWritable = registry.create("delete-tool-test")
        val dirLocked = registry.create("delete-tool-test")
        val deletable = dirWritable.resolve("deletable.txt")
        val undeletable = dirLocked.resolve("undeletable.txt")

        Files.writeString(deletable, "content", StandardCharsets.UTF_8)
        Files.writeString(undeletable, "content", StandardCharsets.UTF_8)
        dirLocked.toFile().setWritable(false)

        val result = tool.execute(args(listOf(deletable.toString(), undeletable.toString())))

        dirLocked.toFile().setWritable(true)

        result shouldContain "Failed to delete"
        result shouldContain undeletable.toString()
        deletable.exists() shouldBe false
      }

      // ── Path resolution ───────────────────────────────────────────────────────

      test("relative path is resolved against user.dir") { _ ->
        val relativeName = "relative-delete-tool-test-$$$.txt"
        val absolutePath = java.nio.file.Path.of(System.getProperty("user.dir")).resolve(relativeName)

        Files.writeString(absolutePath, "content", StandardCharsets.UTF_8)

        val result = tool.execute(args(listOf(relativeName)))

        result shouldBe "Deleted 1 file(s) successfully."
        absolutePath.exists() shouldBe false
      }
    }
}
