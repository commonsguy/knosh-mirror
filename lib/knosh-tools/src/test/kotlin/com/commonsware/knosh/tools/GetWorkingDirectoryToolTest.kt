package com.commonsware.knosh.tools

import com.commonsware.knosh.common.RuntimeContext
import de.infix.testBalloon.framework.core.testSuite
import io.kotest.matchers.booleans.shouldBeTrue
import io.kotest.matchers.shouldBe
import okio.FileSystem
import okio.Path.Companion.toPath

val GetWorkingDirectoryToolTest by testSuite {
  val tool = GetWorkingDirectoryTool(RuntimeContext())

  test("result matches System.getProperty(user.dir)") {
    val result = tool.execute(GetWorkingDirectoryTool.Args())

    result shouldBe System.getProperty("user.dir")
  }

  test("result is an absolute path") {
    val result = tool.execute(GetWorkingDirectoryTool.Args())

    result.toPath().isAbsolute.shouldBeTrue()
  }

  test("result is an existing directory") {
    val result = tool.execute(GetWorkingDirectoryTool.Args())

    FileSystem.SYSTEM.metadata(result.toPath()).isDirectory.shouldBeTrue()
  }
}
