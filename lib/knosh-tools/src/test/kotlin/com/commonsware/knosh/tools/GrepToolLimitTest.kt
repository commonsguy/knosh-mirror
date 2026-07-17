package com.commonsware.knosh.tools

import de.infix.testBalloon.framework.core.testSuite
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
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

  test("a near-zero time budget aborts a long scan and returns a time-budget note") {
    FakeContext().use { fakeCtx ->
      val tool = GrepTool(Dispatchers.Unconfined, fakeCtx.context, timeoutNanos = 1L)
      val root = fakeCtx.workDir / "grep-timeout"

      fakeCtx.fakeFs.createDirectories(root)
      fakeCtx.fakeFs.write(root / "f.txt") { writeUtf8("a".repeat(100000)) }

      val result = tool.execute(GrepTool.Args(pattern = "z", path = root.toString()))

      result shouldContain "time budget"
    }
  }

  test("a time budget exhausted with zero matches returns a budget note, not 'No matches found'") {
    FakeContext().use { fakeCtx ->
      val tool = GrepTool(Dispatchers.Unconfined, fakeCtx.context, timeoutNanos = 1L)
      val root = fakeCtx.workDir / "grep-timeout-zero"

      fakeCtx.fakeFs.createDirectories(root)
      fakeCtx.fakeFs.write(root / "f.txt") { writeUtf8("a".repeat(100000)) }

      val result = tool.execute(GrepTool.Args(pattern = "z", path = root.toString()))

      result shouldContain "time budget"
      result shouldNotContain "No matches found"
    }
  }

  test("a small line-length cap truncates matching to the first N characters") {
    FakeContext().use { fakeCtx ->
      val tool = GrepTool(Dispatchers.Unconfined, fakeCtx.context, maxLineLength = 10)
      val root = fakeCtx.workDir / "grep-linecap"

      fakeCtx.fakeFs.createDirectories(root)
      fakeCtx.fakeFs.write(root / "f.txt") { writeUtf8("hitXXXXXX\n" + "X".repeat(20) + "hit\n") }

      val result = tool.execute(GrepTool.Args(pattern = "hit", path = root.toString()))

      result shouldContain "Found 1 matches"
      result shouldContain "Line 1"
      result shouldNotContain "Line 2"
    }
  }

  test("a normal pattern under the default budget returns all matches without a time-budget note") {
    FakeContext().use { fakeCtx ->
      val tool = GrepTool(Dispatchers.Unconfined, fakeCtx.context)
      val root = fakeCtx.workDir / "grep-negative"

      fakeCtx.fakeFs.createDirectories(root)
      fakeCtx.fakeFs.write(root / "f.txt") { writeUtf8("hit\nhit\nhit\n") }

      val result = tool.execute(GrepTool.Args(pattern = "hit", path = root.toString()))

      result shouldContain "Found 3 matches"
      result shouldNotContain "time budget"
    }
  }

  test("a timeout that occurs after some matches were already collected reports both") {
    FakeContext().use { fakeCtx ->
      // The deadline is already expired, but the clock is only checked every CLOCK_CHECK_INTERVAL (8192)
      // charAt() calls. "a.txt" has a short matching line that never crosses that interval, so it is
      // scanned to completion and its match is collected. "b.txt" has a long non-matching line that
      // crosses the interval, triggering the (already-expired) clock check and aborting the scan.
      // FileSystem.list() is documented to return natural (alphabetical) order, so "a.txt" is always
      // scanned before "b.txt".
      val tool = GrepTool(Dispatchers.Unconfined, fakeCtx.context, timeoutNanos = 1L)
      val root = fakeCtx.workDir / "grep-partial-timeout"

      fakeCtx.fakeFs.createDirectories(root)
      fakeCtx.fakeFs.write(root / "a.txt") { writeUtf8("hit\n") }
      fakeCtx.fakeFs.write(root / "b.txt") { writeUtf8("z".repeat(100000) + "\n") }

      val result = tool.execute(GrepTool.Args(pattern = "hit", path = root.toString()))

      result shouldContain "hit"
      result shouldContain "time budget"
    }
  }

  test("a clock check that fires before the deadline does not interrupt the scan") {
    FakeContext().use { fakeCtx ->
      // The default (non-expired) timeout is used with a line long enough to cross CLOCK_CHECK_INTERVAL
      // (8192) at least once. This exercises the clock-check-fires-but-deadline-not-passed combination
      // without throwing, since the match is still found afterward.
      val tool = GrepTool(Dispatchers.Unconfined, fakeCtx.context)
      val root = fakeCtx.workDir / "grep-clock-check-no-timeout"

      fakeCtx.fakeFs.createDirectories(root)
      fakeCtx.fakeFs.write(root / "f.txt") { writeUtf8("a".repeat(9000) + "hit\n") }

      val result = tool.execute(GrepTool.Args(pattern = "hit", path = root.toString()))

      result shouldContain "Found 1 matches"
      result shouldNotContain "time budget"
    }
  }
}
