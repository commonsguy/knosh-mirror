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

  test("default userHome equals user.home system property") {
    val context = RuntimeContext()

    context.userHome shouldBe System.getProperty("user.home").toPath()
  }

  test("explicit userHome is exposed unchanged") {
    val customHome = "/custom/home".toPath()
    val context = RuntimeContext(userHome = customHome)

    context.userHome shouldBe customHome
  }

  test("default envLookup delegates to System.getenv") {
    val context = RuntimeContext()

    context.envLookup("PATH") shouldBe System.getenv("PATH")
  }

  test("explicit envLookup is exposed unchanged") {
    val context = RuntimeContext(envLookup = { name -> if (name == "FOO") "bar" else null })

    context.envLookup("FOO") shouldBe "bar"
  }
}
