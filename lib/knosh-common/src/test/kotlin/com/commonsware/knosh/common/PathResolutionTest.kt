package com.commonsware.knosh.common

import de.infix.testBalloon.framework.core.testSuite
import io.kotest.matchers.shouldBe
import okio.Path.Companion.toPath

val PathResolutionTest by testSuite {
  val workingDir = "/work".toPath()
  val userHome = "/home/user".toPath()

  // resolveAndNormalize: relative paths

  test("relative path resolves under workingDir") {
    resolveAndNormalize("src/main/Foo.kt", workingDir, userHome) shouldBe "/work/src/main/Foo.kt".toPath()
  }

  test("relative path with .. segments escaping workingDir is collapsed") {
    resolveAndNormalize("../../etc/passwd", workingDir, userHome) shouldBe "/etc/passwd".toPath()
  }

  test("relative path with redundant . and double-slash segments is normalized") {
    resolveAndNormalize("./a//./b/../c", workingDir, userHome) shouldBe "/work/a/c".toPath()
  }

  // resolveAndNormalize: absolute paths

  test("absolute path with .. segments is collapsed") {
    resolveAndNormalize("/allowed/../../etc/passwd", workingDir, userHome) shouldBe "/etc/passwd".toPath()
  }

  test("absolute path with redundant . and double-slash segments is normalized") {
    resolveAndNormalize("/a//./b/../c", workingDir, userHome) shouldBe "/a/c".toPath()
  }

  test("already-normalized absolute path is returned unchanged") {
    resolveAndNormalize("/allowed/dir/file.kt", workingDir, userHome) shouldBe "/allowed/dir/file.kt".toPath()
  }

  // resolveAndNormalize: home expansion

  test("tilde-prefixed path is expanded against userHome before resolving") {
    resolveAndNormalize("~/projects/foo.kt", workingDir, userHome) shouldBe "/home/user/projects/foo.kt".toPath()
  }

  test("bare tilde is expanded to userHome") { resolveAndNormalize("~", workingDir, userHome) shouldBe userHome }

  test("\$HOME-prefixed path is expanded against userHome before resolving") {
    resolveAndNormalize("\$HOME/projects/foo.kt", workingDir, userHome) shouldBe "/home/user/projects/foo.kt".toPath()
  }

  // isWithin

  test("isWithin is true when path equals root") { isWithin("/work".toPath(), workingDir) shouldBe true }

  test("isWithin is true when path is a descendant of root") {
    isWithin("/work/src/Foo.kt".toPath(), workingDir) shouldBe true
  }

  test("isWithin is false for a sibling path with a similar name prefix") {
    isWithin("/workother".toPath(), workingDir) shouldBe false
  }

  test("isWithin is false for a path entirely outside root") {
    isWithin("/etc/passwd".toPath(), workingDir) shouldBe false
  }

  test("isWithin is false when path is a strict ancestor of root") { isWithin("/".toPath(), workingDir) shouldBe false }
}
