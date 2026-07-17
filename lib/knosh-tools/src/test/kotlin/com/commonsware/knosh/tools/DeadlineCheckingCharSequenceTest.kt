package com.commonsware.knosh.tools

import de.infix.testBalloon.framework.core.testSuite
import io.kotest.matchers.shouldBe

val DeadlineCheckingCharSequenceTest by testSuite {
  test("subSequence returns a wrapper whose content and length match the requested range") {
    val wrapper = DeadlineCheckingCharSequence("hello world", deadlineNanos = Long.MAX_VALUE)

    val sub = wrapper.subSequence(6, 11)

    (0 until sub.length).map { sub[it] }.joinToString("") shouldBe "world"
    sub.length shouldBe 5
  }
}
