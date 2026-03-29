package com.commonsware.koogler.tools

import de.infix.testBalloon.framework.core.testSuite
import io.kotest.matchers.shouldBe

val HasFilesystemPathsTest by testSuite {
  test("CreateDirectoryTool.Args returns paths") {
    val args = CreateDirectoryTool.Args(paths = listOf("/a", "/b"))
    args.getFilesystemPaths() shouldBe listOf("/a", "/b")
  }

  test("DeleteFileTool.Args returns paths") {
    val args = DeleteFileTool.Args(paths = listOf("/a", "/b"))
    args.getFilesystemPaths() shouldBe listOf("/a", "/b")
  }

  test("FileInfoTool.Args returns paths") {
    val args = FileInfoTool.Args(paths = listOf("/a", "/b"))
    args.getFilesystemPaths() shouldBe listOf("/a", "/b")
  }

  test("GlobTool.Args returns path when non-null") {
    val args = GlobTool.Args(pattern = "**/*.kt", path = "/some/dir")
    args.getFilesystemPaths() shouldBe listOf("/some/dir")
  }

  test("GlobTool.Args returns empty list when path is null") {
    val args = GlobTool.Args(pattern = "**/*.kt")
    args.getFilesystemPaths() shouldBe emptyList()
  }

  test("GrepTool.Args returns path when non-null") {
    val args = GrepTool.Args(pattern = "foo", path = "/some/dir")
    args.getFilesystemPaths() shouldBe listOf("/some/dir")
  }

  test("GrepTool.Args returns empty list when path is null") {
    val args = GrepTool.Args(pattern = "foo")
    args.getFilesystemPaths() shouldBe emptyList()
  }

  test("ListDirectoryTreeTool.Args returns path") {
    val args = ListDirectoryTreeTool.Args(path = "/some/dir", depth = 2)
    args.getFilesystemPaths() shouldBe listOf("/some/dir")
  }

  test("MoveContentTool.Args returns both paths") {
    val args = MoveContentTool.Args(sourcePath = "/src", destinationPath = "/dst")
    args.getFilesystemPaths() shouldBe listOf("/src", "/dst")
  }

  test("TextEditTool.Args returns filePath") {
    val args = TextEditTool.Args(filePath = "/f.kt", oldString = "a", newString = "b")
    args.getFilesystemPaths() shouldBe listOf("/f.kt")
  }

  test("TextReadTool.Args returns filePath") {
    val args = TextReadTool.Args(filePath = "/f.kt", offset = 1)
    args.getFilesystemPaths() shouldBe listOf("/f.kt")
  }

  test("TextWriteTool.Args returns filePath") {
    val args = TextWriteTool.Args(content = "hi", filePath = "/f.kt")
    args.getFilesystemPaths() shouldBe listOf("/f.kt")
  }
}
