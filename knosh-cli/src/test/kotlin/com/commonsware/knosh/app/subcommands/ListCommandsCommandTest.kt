package com.commonsware.knosh.app.subcommands

import com.commonsware.knosh.commands.CommandListing
import com.commonsware.knosh.commands.CommandListingEntry
import com.github.ajalt.clikt.command.test
import de.infix.testBalloon.framework.core.testSuite
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain

internal fun testListCommands(listing: CommandListing): ListCommands = ListCommands(executor = { listing })

val ListCommandsCommandTest by testSuite {
  test("list-commands --help exits with code 0") {
    val result = ListCommands().test("--help")

    result.statusCode shouldBe 0
  }

  test("list-commands exits with code 0") {
    val result = testListCommands(CommandListing("/test/commands", emptyList())).test("")

    result.statusCode shouldBe 0
  }

  test("list-commands prints command name") {
    val listing =
      CommandListing(
        "/test/commands",
        listOf(CommandListingEntry(name = "review", description = "Review changes", agentId = "code-reviewer")),
      )
    val result = testListCommands(listing).test("")

    result.output shouldContain "review"
  }

  test("list-commands prints description") {
    val listing =
      CommandListing(
        "/test/commands",
        listOf(CommandListingEntry(name = "review", description = "Review changes", agentId = "code-reviewer")),
      )
    val result = testListCommands(listing).test("")

    result.output shouldContain "Review changes"
  }

  test("list-commands prints agent ID") {
    val listing =
      CommandListing(
        "/test/commands",
        listOf(CommandListingEntry(name = "review", description = "Review changes", agentId = "code-reviewer")),
      )
    val result = testListCommands(listing).test("")

    result.output shouldContain "code-reviewer"
  }

  test("list-commands shows no-commands message when empty") {
    val result = testListCommands(CommandListing("/test/commands", emptyList())).test("")

    result.output shouldContain "No commands"
  }

  test("list-commands shows commands directory") {
    val result = testListCommands(CommandListing("/my/commands", emptyList())).test("")

    result.output shouldContain "/my/commands"
  }

  test("list-commands sorts by name") {
    val listing =
      CommandListing(
        "/test/commands",
        listOf(
          CommandListingEntry(name = "zzz", description = null, agentId = "agent-a"),
          CommandListingEntry(name = "aaa", description = null, agentId = "agent-b"),
        ),
      )
    val result = testListCommands(listing).test("")

    val aaaIdx = result.output.indexOf("aaa")
    val zzzIdx = result.output.indexOf("zzz")
    aaaIdx shouldBe (aaaIdx.coerceAtMost(zzzIdx))
  }

  test("list-commands executes the provided executor function") {
    var executorCalled = false

    ListCommands(
        executor = {
          executorCalled = true
          CommandListing("/test/commands", emptyList())
        }
      )
      .test("")

    executorCalled shouldBe true
  }

  test("list-commands renders '(none — pass --agentId at invocation)' when agentId is null") {
    val listing =
      CommandListing(
        "/test/commands",
        listOf(CommandListingEntry(name = "review-plan", description = "Reviews plans", agentId = null)),
      )
    val result = testListCommands(listing).test("")

    result.output shouldContain "agent: (none — pass --agentId at invocation)"
  }

  test("list-commands default executor returns a listing") {
    val result = ListCommands().test("")

    result.statusCode shouldBe 0
  }
}
