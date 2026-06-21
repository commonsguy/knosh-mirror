package com.commonsware.knosh.app

import com.commonsware.knosh.agents.AgentStatus
import de.infix.testBalloon.framework.core.testSuite
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain

private const val ESC_CODE = 27

val StatusLineTest by testSuite {
  val clearToEol = "${Char(ESC_CODE)}[K"

  test("label() describes Starting") { AgentStatus.Starting.label() shouldBe "starting…" }

  test("label() describes CallingModel") { AgentStatus.CallingModel.label() shouldBe "calling model…" }

  test("label() includes the tool name for RunningTool") {
    AgentStatus.RunningTool("grep").label() shouldBe "running tool: grep"
  }

  test("update() advances through the Braille frames in order") {
    val fragments = mutableListOf<String>()
    val line = StatusLine { fragments += it }

    repeat(3) { line.update(AgentStatus.CallingModel) }

    fragments[0] shouldContain "⣾"
    fragments[1] shouldContain "⣽"
    fragments[2] shouldContain "⣻"
  }

  test("update() rotates back to the first frame after the eighth") {
    val fragments = mutableListOf<String>()
    val line = StatusLine { fragments += it }

    repeat(9) { line.update(AgentStatus.CallingModel) }

    fragments[0] shouldContain "⣾"
    fragments[8] shouldContain "⣾"
  }

  test("update() renders carriage return, frame, label, and clear-to-end-of-line") {
    val fragments = mutableListOf<String>()
    val line = StatusLine { fragments += it }

    line.update(AgentStatus.RunningTool("grep"))

    fragments.single() shouldBe "\r⣾ running tool: grep$clearToEol"
  }

  test("clear() erases the line") {
    val fragments = mutableListOf<String>()
    val line = StatusLine { fragments += it }

    line.clear()

    fragments.single() shouldBe "\r$clearToEol"
  }

  test("default writer targets stderr without throwing") {
    val line = StatusLine()

    line.update(AgentStatus.Starting)
    line.clear()
  }
}
