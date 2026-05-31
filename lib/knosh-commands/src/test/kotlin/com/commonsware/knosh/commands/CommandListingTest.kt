package com.commonsware.knosh.commands

import de.infix.testBalloon.framework.core.testSuite
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe

val CommandListingTest by testSuite {
  test("CommandListingEntry stores name, description, and agentId") {
    val entry = CommandListingEntry("review", "Review changes", "code-reviewer")

    entry.name shouldBe "review"
    entry.description shouldBe "Review changes"
    entry.agentId shouldBe "code-reviewer"
  }

  test("CommandListingEntry description can be null") {
    val entry = CommandListingEntry("foo", null, "agent-a")

    entry.description.shouldBeNull()
  }

  test("CommandListing stores commandsDir and commands") {
    val entries = listOf(CommandListingEntry("alpha", null, "a"), CommandListingEntry("beta", "Beta", "b"))
    val listing = CommandListing("/some/dir", entries)

    listing.commandsDir shouldBe "/some/dir"
    listing.commands shouldHaveSize 2
    listing.commands[0].name shouldBe "alpha"
    listing.commands[1].name shouldBe "beta"
  }

  test("CommandListingEntry equality") {
    val a = CommandListingEntry("x", "desc", "agent")
    val b = CommandListingEntry("x", "desc", "agent")

    a shouldBe b
  }
}
