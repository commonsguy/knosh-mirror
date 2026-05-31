package com.commonsware.knosh.commands

import de.infix.testBalloon.framework.core.testSuite
import io.kotest.matchers.string.shouldContain

val CommandLoadErrorTest by testSuite {
  test("Malformed message includes command name and underlying reason") {
    val err = CommandLoadError.Malformed("foo", "missing colon")

    err.message shouldContain "foo"
    err.message shouldContain "missing colon"
  }

  test("MissingAgent message names the command") {
    val err = CommandLoadError.MissingAgent("foo")

    err.message shouldContain "foo"
    err.message shouldContain "agent"
  }

  test("UnknownAgent message includes the unknown agent ID") {
    val err = CommandLoadError.UnknownAgent("foo", "ghost-agent")

    err.message shouldContain "ghost-agent"
  }

  test("DuplicateName names both the file command and the built-in it collides with") {
    val err = CommandLoadError.DuplicateName("init")

    err.message shouldContain "init"
    err.message shouldContain "built-in"
  }

  test("ReadFailed message includes command name and reason") {
    val err = CommandLoadError.ReadFailed("foo", "permission denied")

    err.message shouldContain "foo"
    err.message shouldContain "permission denied"
  }
}
