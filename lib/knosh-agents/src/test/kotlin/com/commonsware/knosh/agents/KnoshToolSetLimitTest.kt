package com.commonsware.knosh.agents

import com.commonsware.knosh.common.RuntimeContext
import com.commonsware.knosh.tools.GlobTool
import com.commonsware.knosh.tools.ToolLimits
import de.infix.testBalloon.framework.core.testSuite
import io.kotest.matchers.string.shouldContain
import kotlinx.coroutines.Dispatchers
import okio.Path.Companion.toPath
import okio.fakefilesystem.FakeFileSystem

val KnoshToolSetLimitTest by testSuite {
  test("build threads toolLimits into the glob tool") {
    val fakeFs = FakeFileSystem()
    val workDir = "/work".toPath()

    fakeFs.createDirectories(workDir)
    fakeFs.write(workDir / "a.kt") { writeUtf8("") }
    fakeFs.write(workDir / "b.kt") { writeUtf8("") }
    fakeFs.write(workDir / "c.kt") { writeUtf8("") }

    val context = RuntimeContext(fileSystem = fakeFs, workingDir = workDir)
    val toolSet = KnoshToolSet(Dispatchers.Unconfined, context)
    val registry = toolSet.build(minimalConfig(), toolLimits = ToolLimits(globMaxFiles = 1))

    @Suppress("UNCHECKED_CAST")
    val glob = registry.tools.single { it.name == "glob" } as PermissionCheckDecorator<Any, Any>
    val result = glob.execute(GlobTool.Args(pattern = "*.kt")) as String

    result shouldContain "showing first 1 results"
  }
}
