package com.commonsware.knosh.tools.util

import de.infix.testBalloon.framework.core.testSuite
import io.kotest.matchers.shouldBe
import okio.Path.Companion.toPath

val FileSearchTest by testSuite {
  val workingDir = "/work".toPath()
  val userHome = "/home/user".toPath()

  // resolvePath

  test("resolvePath resolves a relative path under workingDir") {
    resolvePath("src/main/Foo.kt", workingDir, userHome) shouldBe "/work/src/main/Foo.kt".toPath()
  }

  test("resolvePath collapses .. segments escaping workingDir") {
    resolvePath("../../etc/passwd", workingDir, userHome) shouldBe "/etc/passwd".toPath()
  }

  test("resolvePath expands a tilde-prefixed path against userHome") {
    resolvePath("~/projects/foo.kt", workingDir, userHome) shouldBe "/home/user/projects/foo.kt".toPath()
  }

  test("resolvePath expands a \$HOME-prefixed path against userHome") {
    resolvePath("\$HOME/projects/foo.kt", workingDir, userHome) shouldBe "/home/user/projects/foo.kt".toPath()
  }

  test("resolvePath returns an already-normalized absolute path unchanged") {
    resolvePath("/allowed/dir/file.kt", workingDir, userHome) shouldBe "/allowed/dir/file.kt".toPath()
  }

  // resolveSearchRoot

  test("resolveSearchRoot returns workingDir when pathString is null") {
    resolveSearchRoot(null, workingDir, userHome) shouldBe workingDir
  }

  test("resolveSearchRoot resolves a relative path under workingDir") {
    resolveSearchRoot("sub/dir", workingDir, userHome) shouldBe "/work/sub/dir".toPath()
  }

  test("resolveSearchRoot collapses .. segments escaping workingDir") {
    resolveSearchRoot("../../etc", workingDir, userHome) shouldBe "/etc".toPath()
  }

  test("resolveSearchRoot expands a tilde-prefixed path against userHome") {
    resolveSearchRoot("~/projects", workingDir, userHome) shouldBe "/home/user/projects".toPath()
  }
}
