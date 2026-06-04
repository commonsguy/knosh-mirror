package com.commonsware.knosh.commands

import de.infix.testBalloon.framework.core.testSuite
import io.kotest.matchers.shouldBe

val CommandOptionSpecTest by testSuite {
  test("CommandOptionSpec equality by all fields") {
    val a = CommandOptionSpec("format", "Output format", OptionType.StringType, required = false, multiple = false)
    val b = CommandOptionSpec("format", "Output format", OptionType.StringType, required = false, multiple = false)

    a shouldBe b
  }

  test("CommandOptionSpec with different names are not equal") {
    val a = CommandOptionSpec("format", null, OptionType.StringType, required = false, multiple = false)
    val b = CommandOptionSpec("output", null, OptionType.StringType, required = false, multiple = false)

    (a == b) shouldBe false
  }

  test("OptionType.StringType is a singleton") { OptionType.StringType shouldBe OptionType.StringType }

  test("OptionType.IntType is a singleton") { OptionType.IntType shouldBe OptionType.IntType }

  test("OptionType.FloatType is a singleton") { OptionType.FloatType shouldBe OptionType.FloatType }

  test("OptionType.BooleanFlagType is a singleton") { OptionType.BooleanFlagType shouldBe OptionType.BooleanFlagType }

  test("OptionType.FileType is a singleton") { OptionType.FileType shouldBe OptionType.FileType }

  test("OptionType.ChoiceType equality with same choices") {
    val a = OptionType.ChoiceType(listOf("red", "green", "blue"))
    val b = OptionType.ChoiceType(listOf("red", "green", "blue"))

    a shouldBe b
  }

  test("OptionType.ChoiceType not equal when choices differ") {
    val a = OptionType.ChoiceType(listOf("red", "green"))
    val b = OptionType.ChoiceType(listOf("red", "blue"))

    (a == b) shouldBe false
  }

  test("OptionType singletons are not equal to each other") {
    (OptionType.StringType == OptionType.IntType) shouldBe false
    (OptionType.IntType == OptionType.FloatType) shouldBe false
  }
}
