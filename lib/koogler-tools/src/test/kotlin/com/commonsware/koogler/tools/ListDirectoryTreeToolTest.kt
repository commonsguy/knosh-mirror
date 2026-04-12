package com.commonsware.koogler.tools

import ai.koog.agents.core.tools.ToolException
import de.infix.testBalloon.framework.core.testSuite
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import io.kotest.matchers.string.shouldStartWith
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.name
import kotlinx.coroutines.Dispatchers

val ListDirectoryTreeToolTest by testSuite {
  val tool = ListDirectoryTreeTool(Dispatchers.IO)

  fun args(path: String, depth: Int = 3) = ListDirectoryTreeTool.Args(path = path, depth = depth)

  testFixture { TempDirRegistry() } closeWith
    { testsSucceeded ->
      if (testsSucceeded) deleteAll()
    } asParameterForEach
    {
      // ── Root line ─────────────────────────────────────────────────────────────

      test("root directory name appears on first line with trailing slash") { registry ->
        val root = registry.create("tree-tool-test")

        val result = tool.execute(args(root.toString(), 0))

        result shouldStartWith "${root.name}/"
      }

      // ── Depth semantics ───────────────────────────────────────────────────────

      test("depth=0 shows immediate children only") { registry ->
        val root = registry.create("tree-tool-test")
        val child = Files.createDirectory(root.resolve("child"))
        Files.createDirectory(child.resolve("grandchild"))

        val result = tool.execute(args(root.toString(), 0))

        result shouldContain "child/"
        result shouldNotContain "grandchild"
      }

      test("depth=1 shows children and grandchildren") { registry ->
        val root = registry.create("tree-tool-test")
        val child = Files.createDirectory(root.resolve("child"))
        Files.createDirectory(child.resolve("grandchild"))

        val result = tool.execute(args(root.toString(), 1))

        result shouldContain "child/"
        result shouldContain "grandchild/"
      }

      test("depth=0 with empty directory returns just the root line") { registry ->
        val root = registry.create("tree-tool-test")

        val result = tool.execute(args(root.toString(), 0))

        result shouldBe "${root.name}/"
      }

      test("directory at depth limit appears but its children are not expanded") { registry ->
        val root = registry.create("tree-tool-test")
        val child = Files.createDirectory(root.resolve("child"))
        Files.createDirectory(child.resolve("grandchild"))
        Files.createDirectory(child.resolve("another-grandchild"))

        val result = tool.execute(args(root.toString(), 0))

        result shouldContain "child/"
        result shouldNotContain "grandchild"
        result shouldNotContain "another-grandchild"
      }

      // ── Formatting ────────────────────────────────────────────────────────────

      test("directories have trailing slash") { registry ->
        val root = registry.create("tree-tool-test")
        Files.createDirectory(root.resolve("subdir"))

        val result = tool.execute(args(root.toString(), 0))

        result shouldContain "subdir/"
      }

      test("files have no trailing slash") { registry ->
        val root = registry.create("tree-tool-test")
        Files.writeString(root.resolve("file.txt"), "content")

        val result = tool.execute(args(root.toString(), 0))

        result shouldContain "file.txt"
        result shouldNotContain "file.txt/"
      }

      test("children are indented two spaces per level") { registry ->
        val root = registry.create("tree-tool-test")
        val child = Files.createDirectory(root.resolve("child"))
        Files.createDirectory(child.resolve("grandchild"))

        val result = tool.execute(args(root.toString(), 1))

        result shouldContain "\n  child/"
        result shouldContain "\n    grandchild/"
      }

      // ── Sorting ───────────────────────────────────────────────────────────────

      test("entries within a directory are sorted alphabetically") { registry ->
        val root = registry.create("tree-tool-test")
        Files.writeString(root.resolve("zebra.txt"), "z")
        Files.writeString(root.resolve("apple.txt"), "a")
        Files.writeString(root.resolve("mango.txt"), "m")

        val result = tool.execute(args(root.toString(), 0))

        val appleIdx = result.indexOf("apple.txt")
        val mangoIdx = result.indexOf("mango.txt")
        val zebraIdx = result.indexOf("zebra.txt")

        (appleIdx < mangoIdx) shouldBe true
        (mangoIdx < zebraIdx) shouldBe true
      }

      // ── Mixed content ─────────────────────────────────────────────────────────

      test("mix of files and directories all appear in output") { registry ->
        val root = registry.create("tree-tool-test")
        Files.createDirectory(root.resolve("src"))
        Files.writeString(root.resolve("README.md"), "readme")
        Files.writeString(root.resolve("build.gradle.kts"), "build")

        val result = tool.execute(args(root.toString(), 0))

        result shouldContain "src/"
        result shouldContain "README.md"
        result shouldContain "build.gradle.kts"
      }

      // ── Error cases ───────────────────────────────────────────────────────────

      test("non-existent path throws with 'does not exist' message") { registry ->
        val missing = registry.create("tree-tool-test").resolve("missing")

        shouldThrow<ToolException.ValidationFailure> { tool.execute(args(missing.toString(), 0)) }.message shouldContain
          "does not exist"
      }

      test("file path throws with 'not a directory' message") { registry ->
        val file = registry.create("tree-tool-test").resolve("file.txt")
        Files.writeString(file, "content")

        shouldThrow<ToolException.ValidationFailure> { tool.execute(args(file.toString(), 0)) }.message shouldContain
          "not a directory"
      }

      test("negative depth throws with 'non-negative' message") { registry ->
        val root = registry.create("tree-tool-test")

        shouldThrow<ToolException.ValidationFailure> { tool.execute(args(root.toString(), -1)) }.message shouldContain
          "non-negative"
      }

      // ── Path resolution ───────────────────────────────────────────────────────

      test("relative path is resolved against user.dir") { _ ->
        val relativeName = "relative-tree-tool-test-$$$"
        val absolutePath = Path.of(System.getProperty("user.dir")).resolve(relativeName)
        Files.createDirectory(absolutePath)

        try {
          val result = tool.execute(args(relativeName, 0))

          result shouldStartWith "$relativeName/"
        } finally {
          absolutePath.toFile().deleteRecursively()
        }
      }

      test("unreadable subdirectory is shown as an inline error in the tree") { registry ->
        val root = registry.create("list-dir-tree-test")
        val locked = Files.createDirectory(root.resolve("locked"))

        locked.toFile().setReadable(false)

        val result = tool.execute(args(root.toString()))

        locked.toFile().setReadable(true)

        result shouldContain "error listing directory"
      }
    }
}
