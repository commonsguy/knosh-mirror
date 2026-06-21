package com.commonsware.knosh.tools

import de.infix.testBalloon.framework.core.testSuite
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import kotlinx.coroutines.Dispatchers

val GlobToolLimitTest by testSuite {
  test("a custom maxFiles truncates the result list and appends the note") {
    FakeContext().use { fakeCtx ->
      val tool = GlobTool(Dispatchers.Unconfined, fakeCtx.context, maxFiles = 2)
      val root = fakeCtx.workDir / "glob-limit"

      fakeCtx.fakeFs.createDirectories(root)
      fakeCtx.fakeFs.write(root / "a.kt") { writeUtf8("") }
      fakeCtx.fakeFs.write(root / "b.kt") { writeUtf8("") }
      fakeCtx.fakeFs.write(root / "c.kt") { writeUtf8("") }

      val result = tool.execute(GlobTool.Args(pattern = "*.kt", path = root.toString()))

      result shouldContain "showing first 2 results"
      result.lineSequence().count { it.endsWith(".kt") } shouldBe 2
    }
  }

  test("the default maxFiles returns all matches without a truncation note") {
    FakeContext().use { fakeCtx ->
      val tool = GlobTool(Dispatchers.Unconfined, fakeCtx.context)
      val root = fakeCtx.workDir / "glob-default"

      fakeCtx.fakeFs.createDirectories(root)
      fakeCtx.fakeFs.write(root / "a.kt") { writeUtf8("") }
      fakeCtx.fakeFs.write(root / "b.kt") { writeUtf8("") }

      val result = tool.execute(GlobTool.Args(pattern = "*.kt", path = root.toString()))

      result.lineSequence().count { it.endsWith(".kt") } shouldBe 2
    }
  }
}
