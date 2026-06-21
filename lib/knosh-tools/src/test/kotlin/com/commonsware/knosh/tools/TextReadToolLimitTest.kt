package com.commonsware.knosh.tools

import de.infix.testBalloon.framework.core.testSuite
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import kotlinx.coroutines.Dispatchers

val TextReadToolLimitTest by testSuite {
  test("a custom maxBytes caps output and reports the cap in KB") {
    FakeContext().use { fakeCtx ->
      val tool = TextReadTool(Dispatchers.Unconfined, fakeCtx.context, maxBytes = 1024)
      val path = fakeCtx.workDir / "big.txt"
      val content = (1..500).joinToString("\n") { "line-number-$it-with-some-padding-text" }

      fakeCtx.fakeFs.write(path) { writeUtf8(content) }

      val result = tool.execute(TextReadTool.Args(filePath = path.toString(), offset = 1))

      result shouldContain "Output capped at 1 KB"
      result shouldNotContain "End of file"
    }
  }

  test("the default maxBytes reads a small file in full") {
    FakeContext().use { fakeCtx ->
      val tool = TextReadTool(Dispatchers.Unconfined, fakeCtx.context)
      val path = fakeCtx.workDir / "small.txt"

      fakeCtx.fakeFs.write(path) { writeUtf8("one\ntwo\nthree") }

      val result = tool.execute(TextReadTool.Args(filePath = path.toString(), offset = 1))

      result shouldContain "End of file - total 3 lines"
    }
  }
}
