package com.commonsware.knosh.commands

import de.infix.testBalloon.framework.core.testSuite
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain

val CommandLoadExceptionTest by testSuite {
  test("errors list is preserved") {
    val errors = listOf(CommandLoadError.UnknownAgent("foo", "ghost"), CommandLoadError.UnknownAgent("bar", "ghost"))
    val ex = CommandLoadException(errors)

    ex.errors shouldHaveSize 2
    ex.errors shouldBe errors
  }

  test("message concatenates all error messages") {
    val ex =
      CommandLoadException(
        listOf(CommandLoadError.Malformed("foo", "bad yaml"), CommandLoadError.UnknownAgent("bar", "ghost"))
      )

    ex.message!! shouldContain "foo"
    ex.message!! shouldContain "ghost"
  }
}
