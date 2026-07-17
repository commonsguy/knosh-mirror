package com.commonsware.knosh.tools

import ai.koog.agents.core.tools.ToolException
import com.commonsware.knosh.common.RuntimeContext
import de.infix.testBalloon.framework.core.testSuite
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import io.kotest.matchers.string.shouldStartWith
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import okio.ForwardingFileSystem
import okio.Path

val ListDirectoryTreeToolTest by testSuite {
  fun args(path: String, depth: Int = 3) = ListDirectoryTreeTool.Args(path = path, depth = depth)

  testFixture { FakeContext() } closeWith
    { testsSucceeded ->
      if (testsSucceeded) Unit // FakeContext.close() is called by AutoCloseable
    } asParameterForEach
    {
      // ── Root line ─────────────────────────────────────────────────────────────

      test("root directory name appears on first line with trailing slash") { fakeCtx ->
        val tool = ListDirectoryTreeTool(Dispatchers.IO, fakeCtx.context)
        val root = fakeCtx.workDir / "tree-tool-test"

        fakeCtx.fakeFs.createDirectories(root)

        val result = tool.execute(args(root.toString(), 0))

        result shouldStartWith "tree-tool-test/"
      }

      // ── Depth semantics ───────────────────────────────────────────────────────

      test("depth=0 shows immediate children only") { fakeCtx ->
        val tool = ListDirectoryTreeTool(Dispatchers.IO, fakeCtx.context)
        val root = fakeCtx.workDir / "tree-tool-test"
        val child = root / "child"
        val grandchild = child / "grandchild"

        fakeCtx.fakeFs.createDirectories(grandchild)

        val result = tool.execute(args(root.toString(), 0))

        result shouldContain "child/"
        result shouldNotContain "grandchild"
      }

      test("depth=1 shows children and grandchildren") { fakeCtx ->
        val tool = ListDirectoryTreeTool(Dispatchers.IO, fakeCtx.context)
        val root = fakeCtx.workDir / "tree-tool-test"
        val child = root / "child"
        val grandchild = child / "grandchild"

        fakeCtx.fakeFs.createDirectories(grandchild)

        val result = tool.execute(args(root.toString(), 1))

        result shouldContain "child/"
        result shouldContain "grandchild/"
      }

      test("depth=0 with empty directory returns just the root line") { fakeCtx ->
        val tool = ListDirectoryTreeTool(Dispatchers.IO, fakeCtx.context)
        val root = fakeCtx.workDir / "tree-tool-test"

        fakeCtx.fakeFs.createDirectories(root)

        val result = tool.execute(args(root.toString(), 0))

        result shouldBe "tree-tool-test/"
      }

      test("directory at depth limit appears but its children are not expanded") { fakeCtx ->
        val tool = ListDirectoryTreeTool(Dispatchers.IO, fakeCtx.context)
        val root = fakeCtx.workDir / "tree-tool-test"
        val child = root / "child"
        val grandchild1 = child / "grandchild"
        val grandchild2 = child / "another-grandchild"

        fakeCtx.fakeFs.createDirectories(grandchild1)
        fakeCtx.fakeFs.createDirectories(grandchild2)

        val result = tool.execute(args(root.toString(), 0))

        result shouldContain "child/"
        result shouldNotContain "grandchild"
        result shouldNotContain "another-grandchild"
      }

      // ── Formatting ────────────────────────────────────────────────────────────

      test("directories have trailing slash") { fakeCtx ->
        val tool = ListDirectoryTreeTool(Dispatchers.IO, fakeCtx.context)
        val root = fakeCtx.workDir / "tree-tool-test"
        val subdir = root / "subdir"

        fakeCtx.fakeFs.createDirectories(subdir)

        val result = tool.execute(args(root.toString(), 0))

        result shouldContain "subdir/"
      }

      test("files have no trailing slash") { fakeCtx ->
        val tool = ListDirectoryTreeTool(Dispatchers.IO, fakeCtx.context)
        val root = fakeCtx.workDir / "tree-tool-test"
        val file = root / "file.txt"

        fakeCtx.fakeFs.createDirectories(root)
        fakeCtx.fakeFs.write(file) { writeUtf8("content") }

        val result = tool.execute(args(root.toString(), 0))

        result shouldContain "file.txt"
        result shouldNotContain "file.txt/"
      }

      test("children are indented two spaces per level") { fakeCtx ->
        val tool = ListDirectoryTreeTool(Dispatchers.IO, fakeCtx.context)
        val root = fakeCtx.workDir / "tree-tool-test"
        val child = root / "child"
        val grandchild = child / "grandchild"

        fakeCtx.fakeFs.createDirectories(grandchild)

        val result = tool.execute(args(root.toString(), 1))

        result shouldContain "\n  child/"
        result shouldContain "\n    grandchild/"
      }

      // ── Sorting ───────────────────────────────────────────────────────────────

      test("entries within a directory are sorted alphabetically") { fakeCtx ->
        val tool = ListDirectoryTreeTool(Dispatchers.IO, fakeCtx.context)
        val root = fakeCtx.workDir / "tree-tool-test"

        fakeCtx.fakeFs.createDirectories(root)
        fakeCtx.fakeFs.write(root / "zebra.txt") { writeUtf8("z") }
        fakeCtx.fakeFs.write(root / "apple.txt") { writeUtf8("a") }
        fakeCtx.fakeFs.write(root / "mango.txt") { writeUtf8("m") }

        val result = tool.execute(args(root.toString(), 0))

        val appleIdx = result.indexOf("apple.txt")
        val mangoIdx = result.indexOf("mango.txt")
        val zebraIdx = result.indexOf("zebra.txt")

        (appleIdx < mangoIdx) shouldBe true
        (mangoIdx < zebraIdx) shouldBe true
      }

      // ── Mixed content ─────────────────────────────────────────────────────────

      test("mix of files and directories all appear in output") { fakeCtx ->
        val tool = ListDirectoryTreeTool(Dispatchers.IO, fakeCtx.context)
        val root = fakeCtx.workDir / "tree-tool-test"

        fakeCtx.fakeFs.createDirectories(root / "src")
        fakeCtx.fakeFs.write(root / "README.md") { writeUtf8("readme") }
        fakeCtx.fakeFs.write(root / "build.gradle.kts") { writeUtf8("build") }

        val result = tool.execute(args(root.toString(), 0))

        result shouldContain "src/"
        result shouldContain "README.md"
        result shouldContain "build.gradle.kts"
      }

      // ── Error cases ───────────────────────────────────────────────────────────

      test("non-existent path throws with 'does not exist' message") { fakeCtx ->
        val tool = ListDirectoryTreeTool(Dispatchers.IO, fakeCtx.context)
        val missing = fakeCtx.workDir / "tree-tool-test" / "missing"

        shouldThrow<ToolException.ValidationFailure> { tool.execute(args(missing.toString(), 0)) }.message shouldContain
          "does not exist"
      }

      test("file path throws with 'not a directory' message") { fakeCtx ->
        val tool = ListDirectoryTreeTool(Dispatchers.IO, fakeCtx.context)
        val file = fakeCtx.workDir / "file.txt"

        fakeCtx.fakeFs.write(file) { writeUtf8("content") }

        shouldThrow<ToolException.ValidationFailure> { tool.execute(args(file.toString(), 0)) }.message shouldContain
          "not a directory"
      }

      test("negative depth throws with 'non-negative' message") { fakeCtx ->
        val tool = ListDirectoryTreeTool(Dispatchers.IO, fakeCtx.context)
        val root = fakeCtx.workDir / "tree-tool-test"

        fakeCtx.fakeFs.createDirectories(root)

        shouldThrow<ToolException.ValidationFailure> { tool.execute(args(root.toString(), -1)) }.message shouldContain
          "non-negative"
      }

      // ── Path resolution ───────────────────────────────────────────────────────

      test("relative path is resolved against workingDir") { fakeCtx ->
        val tool = ListDirectoryTreeTool(Dispatchers.IO, fakeCtx.context)
        val relPath = "relative-tree-tool-test"
        val root = fakeCtx.workDir / relPath

        fakeCtx.fakeFs.createDirectories(root)

        val result = tool.execute(args(relPath, 0))

        result shouldStartWith "$relPath/"
      }

      // ── Directory listing failure ─────────────────────────────────────────────

      test("a subdirectory that cannot be listed is reported inline and the rest of the tree still renders") { fakeCtx
        ->
        val root = fakeCtx.workDir / "tree-tool-test"
        val unreadable = root / "unreadable"

        fakeCtx.fakeFs.createDirectories(unreadable)
        fakeCtx.fakeFs.write(root / "sibling.txt") { writeUtf8("content") }

        val flakyFs =
          object : ForwardingFileSystem(fakeCtx.fakeFs) {
            override fun list(dir: Path): List<Path> {
              if (dir == unreadable) throw IOException("permission denied")

              return super.list(dir)
            }
          }
        val tool =
          ListDirectoryTreeTool(Dispatchers.IO, RuntimeContext(fileSystem = flakyFs, workingDir = fakeCtx.workDir))

        val result = tool.execute(args(root.toString(), 1))

        result shouldContain "unreadable/"
        result shouldContain "[error listing directory: permission denied]"
        result shouldContain "sibling.txt"
      }
    }
}
