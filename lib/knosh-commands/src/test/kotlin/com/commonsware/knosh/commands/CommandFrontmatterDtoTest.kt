package com.commonsware.knosh.commands

import de.infix.testBalloon.framework.core.testSuite
import io.kotest.matchers.shouldBe

val CommandFrontmatterDtoTest by testSuite {
  test("CommandFrontmatter defaults to all null/empty when constructed with no args") {
    val fm = CommandFrontmatter()

    fm.agent shouldBe null
    fm.description shouldBe null
    fm.options shouldBe emptyList()
  }

  test("CommandFrontmatter stores agent when provided") {
    val fm = CommandFrontmatter(agent = "my-agent")

    fm.agent shouldBe "my-agent"
    fm.description shouldBe null
    fm.options shouldBe emptyList()
  }

  test("CommandFrontmatter stores agent and description when provided") {
    val fm = CommandFrontmatter(agent = "my-agent", description = "My description")

    fm.agent shouldBe "my-agent"
    fm.description shouldBe "My description"
    fm.options shouldBe emptyList()
  }

  test("CommandFrontmatter stores all fields when provided") {
    val option = OptionEntryDto(name = "flag", type = "boolean")
    val fm = CommandFrontmatter(agent = "my-agent", description = "desc", options = listOf(option))

    fm.agent shouldBe "my-agent"
    fm.description shouldBe "desc"
    fm.options shouldBe listOf(option)
  }

  test("CommandFrontmatter equality holds for identical values") {
    val a = CommandFrontmatter(agent = "a", description = "d")
    val b = CommandFrontmatter(agent = "a", description = "d")

    a shouldBe b
  }

  test("OptionEntryDto defaults help, required, multiple, and choices when only name and type provided") {
    val dto = OptionEntryDto(name = "count", type = "int")

    dto.name shouldBe "count"
    dto.type shouldBe "int"
    dto.help shouldBe null
    dto.required shouldBe false
    dto.multiple shouldBe false
    dto.choices shouldBe null
  }

  test("OptionEntryDto stores help when provided") {
    val dto = OptionEntryDto(name = "count", help = "A count", type = "int")

    dto.help shouldBe "A count"
  }

  test("OptionEntryDto stores required=true when provided") {
    val dto = OptionEntryDto(name = "x", type = "string", required = true)

    dto.required shouldBe true
  }

  test("OptionEntryDto stores multiple=true when provided") {
    val dto = OptionEntryDto(name = "x", type = "string", multiple = true)

    dto.multiple shouldBe true
  }

  test("OptionEntryDto stores choices when provided") {
    val dto = OptionEntryDto(name = "x", type = "choice", choices = listOf("a", "b"))

    dto.choices shouldBe listOf("a", "b")
  }

  test("OptionEntryDto stores all fields when provided") {
    val dto =
      OptionEntryDto(
        name = "color",
        help = "Pick a color",
        type = "choice",
        required = true,
        multiple = true,
        choices = listOf("red", "green"),
      )

    dto.name shouldBe "color"
    dto.help shouldBe "Pick a color"
    dto.type shouldBe "choice"
    dto.required shouldBe true
    dto.multiple shouldBe true
    dto.choices shouldBe listOf("red", "green")
  }

  test("OptionEntryDto equality holds for identical values") {
    val a = OptionEntryDto(name = "x", type = "string")
    val b = OptionEntryDto(name = "x", type = "string")

    a shouldBe b
  }

  test("CommandFrontmatter version defaults to null") {
    val fm = CommandFrontmatter()

    fm.version shouldBe null
  }

  test("CommandFrontmatter stores version when provided") {
    val fm = CommandFrontmatter(agent = "a", version = "1.2.3")

    fm.version shouldBe "1.2.3"
  }
}
