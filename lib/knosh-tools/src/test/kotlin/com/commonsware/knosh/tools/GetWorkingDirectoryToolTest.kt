package com.commonsware.knosh.tools

import com.commonsware.knosh.common.RuntimeContext
import de.infix.testBalloon.framework.core.testSuite
import io.kotest.matchers.booleans.shouldBeTrue
import io.kotest.matchers.shouldBe
import java.nio.file.Path
import kotlin.io.path.isDirectory

val GetWorkingDirectoryToolTest by testSuite {
  val tool = GetWorkingDirectoryTool(RuntimeContext())

  test("result matches System.getProperty(user.dir)") {
    val result = tool.execute(GetWorkingDirectoryTool.Args())

    result shouldBe System.getProperty("user.dir")
  }

  test("result is an absolute path") {
    val result = tool.execute(GetWorkingDirectoryTool.Args())

    Path.of(result).isAbsolute.shouldBeTrue()
  }

  test("result is an existing directory") {
    val result = tool.execute(GetWorkingDirectoryTool.Args())

    Path.of(result).isDirectory().shouldBeTrue()
  }
}
