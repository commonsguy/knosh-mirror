package com.commonsware.knosh.commands

import de.infix.testBalloon.framework.core.testSuite
import io.kotest.matchers.shouldBe

val CommandSpecTest by testSuite {
  test("CommandSpec equality is by name + description + agentId + promptBody") {
    val a = CommandSpec("x", "desc", "agent-1", "body")
    val b = CommandSpec("x", "desc", "agent-1", "body")

    a shouldBe b
  }

  test("CommandSpec with different names are not equal") {
    val a = CommandSpec("x", "desc", "agent-1", "body")
    val b = CommandSpec("y", "desc", "agent-1", "body")

    (a == b) shouldBe false
  }

  test("CommandSpec with different options are not equal") {
    val a =
      CommandSpec(
        "x",
        "desc",
        "agent-1",
        "body",
        options = listOf(CommandOptionSpec("flag", null, OptionType.BooleanFlagType, false, false)),
      )
    val b = CommandSpec("x", "desc", "agent-1", "body")

    (a == b) shouldBe false
  }
}
