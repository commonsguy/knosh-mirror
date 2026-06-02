package com.commonsware.knosh.common

import de.infix.testBalloon.framework.core.testSuite
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeSameInstanceAs
import okio.FileSystem
import okio.Path.Companion.toPath
import okio.fakefilesystem.FakeFileSystem

val RuntimeContextTest by testSuite {
  test("default constructor exposes FileSystem.SYSTEM") {
    val context = RuntimeContext()

    context.fileSystem shouldBeSameInstanceAs FileSystem.SYSTEM
  }

  test("explicit fileSystem is exposed unchanged") {
    val fakeFs = FakeFileSystem()
    val context = RuntimeContext(fileSystem = fakeFs)

    context.fileSystem shouldBeSameInstanceAs fakeFs
  }

  test("default workingDir equals user.dir system property") {
    val context = RuntimeContext()

    context.workingDir shouldBe System.getProperty("user.dir").toPath()
  }

  test("explicit workingDir is exposed unchanged") {
    val customDir = "/custom/work".toPath()
    val context = RuntimeContext(workingDir = customDir)

    context.workingDir shouldBe customDir
  }
}
