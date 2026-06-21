package com.commonsware.knosh.tools

import de.infix.testBalloon.framework.core.testSuite
import io.kotest.matchers.string.shouldContain
import kotlinx.coroutines.Dispatchers

val GrepToolLimitTest by testSuite {
  test("a custom maxMatches truncates matches and appends the note") {
    FakeContext().use { fakeCtx ->
      val tool = GrepTool(Dispatchers.Unconfined, fakeCtx.context, maxMatches = 2)
      val root = fakeCtx.workDir / "grep-limit"

      fakeCtx.fakeFs.createDirectories(root)
      fakeCtx.fakeFs.write(root / "f.txt") { writeUtf8("hit\nhit\nhit\nhit\n") }

      val result = tool.execute(GrepTool.Args(pattern = "hit", path = root.toString()))

      result shouldContain "Found 2 matches"
      result shouldContain "showing first 2 matches"
    }
  }

  test("the default maxMatches returns all matches without a truncation note") {
    FakeContext().use { fakeCtx ->
      val tool = GrepTool(Dispatchers.Unconfined, fakeCtx.context)
      val root = fakeCtx.workDir / "grep-default"

      fakeCtx.fakeFs.createDirectories(root)
      fakeCtx.fakeFs.write(root / "f.txt") { writeUtf8("hit\nhit\nhit\n") }

      val result = tool.execute(GrepTool.Args(pattern = "hit", path = root.toString()))

      result shouldContain "Found 3 matches"
    }
  }
}
