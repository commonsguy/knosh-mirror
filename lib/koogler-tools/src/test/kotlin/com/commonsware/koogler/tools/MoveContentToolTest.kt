package com.commonsware.koogler.tools

import de.infix.testBalloon.framework.core.testSuite
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import kotlin.io.path.exists
import kotlin.io.path.readText
import kotlinx.coroutines.Dispatchers

val MoveContentToolTest by testSuite {
  val tool = MoveContentTool(Dispatchers.IO)

  fun args(sourcePath: String, destinationPath: String) =
    MoveContentTool.Args(sourcePath = sourcePath, destinationPath = destinationPath)

  testFixture { TempDirRegistry() } closeWith
    { testsSucceeded ->
      if (testsSucceeded) deleteAll()
    } asParameterForEach
    {
      // ── Basic correctness — files ─────────────────────────────────────────────

      test("file is renamed in the same directory") { registry ->
        val dir = registry.create("move-tool-test")
        val source = dir.resolve("a.txt")
        val destination = dir.resolve("b.txt")

        Files.writeString(source, "content", StandardCharsets.UTF_8)

        tool.execute(args(source.toString(), destination.toString()))

        source.exists() shouldBe false
        destination.exists() shouldBe true
      }

      test("file is moved to a different directory") { registry ->
        val dir = registry.create("move-tool-test")
        val dir1 = Files.createDirectory(dir.resolve("dir1"))
        val dir2 = Files.createDirectory(dir.resolve("dir2"))
        val source = dir1.resolve("file.txt")
        val destination = dir2.resolve("file.txt")

        Files.writeString(source, "content", StandardCharsets.UTF_8)

        tool.execute(args(source.toString(), destination.toString()))

        source.exists() shouldBe false
        destination.exists() shouldBe true
      }

      test("execute returns the success message") { registry ->
        val dir = registry.create("move-tool-test")
        val source = dir.resolve("a.txt")
        val destination = dir.resolve("b.txt")

        Files.writeString(source, "content", StandardCharsets.UTF_8)

        val result = tool.execute(args(source.toString(), destination.toString()))

        result shouldBe "Moved successfully."
      }

      test("file content is preserved after move") { registry ->
        val dir = registry.create("move-tool-test")
        val source = dir.resolve("source.txt")
        val destination = dir.resolve("destination.txt")

        Files.writeString(source, "preserved content", StandardCharsets.UTF_8)

        tool.execute(args(source.toString(), destination.toString()))

        destination.readText() shouldBe "preserved content"
      }

      // ── Basic correctness — directories ───────────────────────────────────────

      test("directory is renamed in the same parent") { registry ->
        val dir = registry.create("move-tool-test")
        val source = Files.createDirectory(dir.resolve("old"))
        val destination = dir.resolve("new")

        Files.writeString(source.resolve("file.txt"), "content", StandardCharsets.UTF_8)

        tool.execute(args(source.toString(), destination.toString()))

        source.exists() shouldBe false
        destination.resolve("file.txt").exists() shouldBe true
      }

      test("directory is moved to a different parent") { registry ->
        val dir = registry.create("move-tool-test")
        val src = Files.createDirectory(dir.resolve("src"))
        val dst = Files.createDirectory(dir.resolve("dst"))
        val source = Files.createDirectory(src.resolve("sub"))
        val destination = dst.resolve("sub")

        Files.writeString(source.resolve("file.txt"), "content", StandardCharsets.UTF_8)

        tool.execute(args(source.toString(), destination.toString()))

        source.exists() shouldBe false
        destination.resolve("file.txt").exists() shouldBe true
      }

      // ── Destination parent creation ───────────────────────────────────────────

      test("missing destination parent directory is created automatically") { registry ->
        val dir = registry.create("move-tool-test")
        val source = dir.resolve("source.txt")
        val destination = dir.resolve("newdir/destination.txt")

        Files.writeString(source, "content", StandardCharsets.UTF_8)

        val result = tool.execute(args(source.toString(), destination.toString()))

        result shouldBe "Moved successfully."
        destination.exists() shouldBe true
      }

      test("missing nested destination parent directories are created automatically") { registry ->
        val dir = registry.create("move-tool-test")
        val source = dir.resolve("source.txt")
        val destination = dir.resolve("a/b/c/destination.txt")

        Files.writeString(source, "content", StandardCharsets.UTF_8)

        val result = tool.execute(args(source.toString(), destination.toString()))

        result shouldBe "Moved successfully."
        destination.exists() shouldBe true
      }

      // ── Error conditions ──────────────────────────────────────────────────────

      test("non-existent source returns an error") { registry ->
        val dir = registry.create("move-tool-test")
        val source = dir.resolve("missing.txt")
        val destination = dir.resolve("destination.txt")

        val result = tool.execute(args(source.toString(), destination.toString()))

        result shouldContain "does not exist"
      }

      test("existing destination returns an error") { registry ->
        val dir = registry.create("move-tool-test")
        val source = dir.resolve("source.txt")
        val destination = dir.resolve("destination.txt")

        Files.writeString(source, "source content", StandardCharsets.UTF_8)
        Files.writeString(destination, "existing content", StandardCharsets.UTF_8)

        val result = tool.execute(args(source.toString(), destination.toString()))

        result shouldContain "already exists"
      }

      test("same source and destination returns an error") { registry ->
        val dir = registry.create("move-tool-test")
        val source = dir.resolve("file.txt")

        Files.writeString(source, "content", StandardCharsets.UTF_8)

        val result = tool.execute(args(source.toString(), source.toString()))

        result shouldContain "same path"
      }

      // ── Path resolution ───────────────────────────────────────────────────────

      test("relative source path is resolved against user.dir") { registry ->
        val dir = registry.create("move-tool-test")
        val destination = dir.resolve("destination.txt")
        val relativeName = "relative-move-tool-test-source-$$$.txt"
        val absoluteSource = java.nio.file.Path.of(System.getProperty("user.dir")).resolve(relativeName)

        Files.writeString(absoluteSource, "content", StandardCharsets.UTF_8)

        val result = tool.execute(args(relativeName, destination.toString()))

        result shouldBe "Moved successfully."
        absoluteSource.exists() shouldBe false
        destination.exists() shouldBe true
      }

      test("relative destination path is resolved against user.dir") { registry ->
        val dir = registry.create("move-tool-test")
        val source = dir.resolve("source.txt")
        val relativeName = "relative-move-tool-test-dest-$$$.txt"
        val absoluteDestination = java.nio.file.Path.of(System.getProperty("user.dir")).resolve(relativeName)

        Files.writeString(source, "content", StandardCharsets.UTF_8)

        val result = tool.execute(args(source.toString(), relativeName))

        result shouldBe "Moved successfully."
        absoluteDestination.exists() shouldBe true
        absoluteDestination.toFile().delete()
      }
    }
}
