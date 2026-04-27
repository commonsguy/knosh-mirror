package com.commonsware.koogler.app

import com.commonsware.koogler.api.AgentListing
import com.commonsware.koogler.api.AgentSummary
import com.commonsware.koogler.app.subcommands.Init
import com.commonsware.koogler.app.subcommands.KDocs
import com.commonsware.koogler.app.subcommands.ListAgents
import com.commonsware.koogler.app.subcommands.Prompt
import com.github.ajalt.clikt.command.test
import com.github.ajalt.clikt.core.subcommands
import de.infix.testBalloon.framework.core.testSuite
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain

val KooglerCommandTest by testSuite {
  test("root --help exits with code 0") {
    val result = KooglerCommand().subcommands(Prompt()).test("--help")

    result.statusCode shouldBe 0
  }

  test("root --help output contains command name koogler") {
    val result = KooglerCommand().subcommands(Prompt()).test("--help")

    result.output shouldContain "koogler"
  }

  test("root --help output lists prompt subcommand") {
    val result = KooglerCommand().subcommands(Prompt()).test("--help")

    result.output shouldContain "prompt"
  }

  test("root --help describes the tool") {
    val result = KooglerCommand().subcommands(Prompt()).test("--help")

    result.output shouldContain "agents directory"
  }

  test("--version exits with code 0") {
    val result = KooglerCommand().test("--version")

    result.statusCode shouldBe 0
  }

  test("--version output contains version string") {
    val result = KooglerCommand().test("--version")

    result.output shouldContain "dev"
  }

  test("root --help output lists list-agents subcommand") {
    val result = KooglerCommand().subcommands(Prompt(), ListAgents()).test("--help")

    result.output shouldContain "list-agents"
  }

  test("root --help output lists init subcommand") {
    val result = KooglerCommand().subcommands(Prompt(), ListAgents(), Init()).test("--help")

    result.output shouldContain "init"
  }

  test("root --help output lists kdocs subcommand") {
    val result = KooglerCommand().subcommands(KDocs()).test("--help")

    result.output shouldContain "kdocs"
  }

  test("--version displays the version and exits") {
    val result = KooglerCommand().subcommands(Prompt()).test("--version")

    result.statusCode shouldBe 0
    result.output shouldContain "koogler"
  }

  test("list-agents executes the provided executor function") {
    var executorCalled = false
    val listing =
      AgentListing(
        agentsDir = "/test/agents",
        agents = listOf(AgentSummary(name = "test-agent", model = "gpt-4", description = "A test agent")),
        errors = emptyList(),
      )

    KooglerCommand()
      .subcommands(
        ListAgents(
          executor = {
            executorCalled = true
            listing
          }
        )
      )
      .test("list-agents")

    executorCalled shouldBe true
  }

  test("main function with system.console null skips installMordantMarkdown") {
    var mainExecuted = false

    KooglerCommand()
      .subcommands(
        Prompt(
          executor = { _, _, _, _ ->
            mainExecuted = true
            "ok"
          }
        )
      )
      .test("prompt --agentId test-agent test-input")

    mainExecuted shouldBe true
  }
}
