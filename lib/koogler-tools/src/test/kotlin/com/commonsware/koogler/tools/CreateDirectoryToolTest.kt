package com.commonsware.koogler.tools

import de.infix.testBalloon.framework.core.testSuite
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import java.nio.file.Files
import kotlin.io.path.isDirectory
import kotlinx.coroutines.Dispatchers

val CreateDirectoryToolTest by testSuite {
  val tool = CreateDirectoryTool(Dispatchers.IO)

  fun args(paths: List<String>) = CreateDirectoryTool.Args(paths = paths)

  testFixture { TempDirRegistry() } closeWith
    { testsSucceeded ->
      if (testsSucceeded) deleteAll()
    } asParameterForEach
    {
      // ── Basic correctness ─────────────────────────────────────────────────────

      test("single directory is created") { registry ->
        val parent = registry.create("create-dir-tool-test")
        val target = parent.resolve("new-dir")

        tool.execute(args(listOf(target.toString())))

        target.isDirectory() shouldBe true
      }

      test("multiple directories are all created") { registry ->
        val parent = registry.create("create-dir-tool-test")
        val dir1 = parent.resolve("alpha")
        val dir2 = parent.resolve("beta")
        val dir3 = parent.resolve("gamma")

        tool.execute(args(listOf(dir1.toString(), dir2.toString(), dir3.toString())))

        dir1.isDirectory() shouldBe true
        dir2.isDirectory() shouldBe true
        dir3.isDirectory() shouldBe true
      }

      test("execute returns the success message") { registry ->
        val parent = registry.create("create-dir-tool-test")
        val target = parent.resolve("new-dir")

        val result = tool.execute(args(listOf(target.toString())))

        result shouldBe "Created 1 directory successfully."
      }

      test("success message uses plural for multiple directories") { registry ->
        val parent = registry.create("create-dir-tool-test")
        val dir1 = parent.resolve("one")
        val dir2 = parent.resolve("two")

        val result = tool.execute(args(listOf(dir1.toString(), dir2.toString())))

        result shouldBe "Created 2 directories successfully."
      }

      test("deep path with missing parents creates all intermediate directories") { registry ->
        val parent = registry.create("create-dir-tool-test")
        val deep = parent.resolve("a/b/c/d")

        tool.execute(args(listOf(deep.toString())))

        deep.isDirectory() shouldBe true
      }

      test("existing directory is treated as success (idempotent)") { registry ->
        val existing = registry.create("create-dir-tool-test")

        val result = tool.execute(args(listOf(existing.toString())))

        result shouldBe "Created 1 directory successfully."
        existing.isDirectory() shouldBe true
      }

      // ── Empty input ───────────────────────────────────────────────────────────

      test("empty path list returns an error") { _ ->
        val result = tool.execute(args(emptyList()))

        result shouldContain "No paths provided"
      }

      // ── Path resolution ───────────────────────────────────────────────────────

      test("relative path is resolved against user.dir") { _ ->
        val relativeName = "relative-create-dir-tool-test-$$$"
        val absolutePath =
          java.nio.file.Path
            .of(System.getProperty("user.dir"))
            .resolve(relativeName)

        try {
          val result = tool.execute(args(listOf(relativeName)))

          result shouldBe "Created 1 directory successfully."
          absolutePath.isDirectory() shouldBe true
        } finally {
          absolutePath.toFile().deleteRecursively()
        }
      }

      // ── Partial failures ──────────────────────────────────────────────────────

      test("undeletable parent causes failure for child and other paths still succeed") { registry ->
        val lockedParent = registry.create("create-dir-tool-test")
        val successTarget = registry.create("create-dir-tool-test").resolve("new-dir")
        val failTarget = lockedParent.resolve("child")

        lockedParent.toFile().setWritable(false)

        val result = tool.execute(args(listOf(failTarget.toString(), successTarget.toString())))

        lockedParent.toFile().setWritable(true)

        result shouldContain "Failed to create"
        result shouldContain failTarget.toString()
        successTarget.isDirectory() shouldBe true
      }

      test("partial failure message includes the failing path") { registry ->
        val lockedParent = registry.create("create-dir-tool-test")
        val failTarget = lockedParent.resolve("child")

        lockedParent.toFile().setWritable(false)

        val result = tool.execute(args(listOf(failTarget.toString())))

        lockedParent.toFile().setWritable(true)

        result shouldContain failTarget.toString()
      }

      test("two failed paths reports plural directories in failure message") { registry ->
        val locked1 = registry.create("create-dir-tool-test")
        val locked2 = registry.create("create-dir-tool-test")
        val fail1 = locked1.resolve("child")
        val fail2 = locked2.resolve("child")

        locked1.toFile().setWritable(false)
        locked2.toFile().setWritable(false)

        val result = tool.execute(args(listOf(fail1.toString(), fail2.toString())))

        locked1.toFile().setWritable(true)
        locked2.toFile().setWritable(true)

        result shouldContain "Failed to create 2 directories"
      }

      test("all-failure result reports zero created") { registry ->
        val lockedParent = registry.create("create-dir-tool-test")
        val failTarget = lockedParent.resolve("child")

        lockedParent.toFile().setWritable(false)

        val result = tool.execute(args(listOf(failTarget.toString())))

        lockedParent.toFile().setWritable(true)

        result shouldContain "Created 0"
        result shouldContain "Failed to create 1 directory"
      }

      // ── Path already occupied by a file ───────────────────────────────────────

      test("path occupied by an existing file causes a failure for that path") { registry ->
        val parent = registry.create("create-dir-tool-test")
        val file = parent.resolve("existing.txt")
        Files.writeString(file, "content")

        val result = tool.execute(args(listOf(file.toString())))

        result shouldContain "Failed to create"
        result shouldContain file.toString()
      }
    }
}
