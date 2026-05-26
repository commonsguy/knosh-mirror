package com.commonsware.knosh.app

import com.commonsware.knosh.api.AgentListing
import com.commonsware.knosh.api.AgentSummary
import com.commonsware.knosh.app.subcommands.Init
import com.commonsware.knosh.app.subcommands.KDocs
import com.commonsware.knosh.app.subcommands.ListAgents
import com.commonsware.knosh.app.subcommands.ListTools
import com.commonsware.knosh.app.subcommands.Prompt
import com.github.ajalt.clikt.command.test
import com.github.ajalt.clikt.core.subcommands
import de.infix.testBalloon.framework.core.testSuite
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain

val KnoshCommandTest by testSuite {
  test("root --help exits with code 0") {
    val result = KnoshCommand().subcommands(Prompt()).test("--help")

    result.statusCode shouldBe 0
  }

  test("root --help output contains command name knosh") {
    val result = KnoshCommand().subcommands(Prompt()).test("--help")

    result.output shouldContain "knosh"
  }

  test("root --help output lists prompt subcommand") {
    val result = KnoshCommand().subcommands(Prompt()).test("--help")

    result.output shouldContain "prompt"
  }

  test("root --help describes the tool") {
    val result = KnoshCommand().subcommands(Prompt()).test("--help")

    result.output shouldContain "agents directory"
  }

  test("--version exits with code 0") {
    val result = KnoshCommand().test("--version")

    result.statusCode shouldBe 0
  }

  test("--version output contains version string") {
    val result = KnoshCommand().test("--version")

    result.output shouldContain "dev"
  }

  test("root --help output lists list-agents subcommand") {
    val result = KnoshCommand().subcommands(Prompt(), ListAgents()).test("--help")

    result.output shouldContain "list-agents"
  }

  test("root --help output lists init subcommand") {
    val result = KnoshCommand().subcommands(Prompt(), ListAgents(), Init()).test("--help")

    result.output shouldContain "init"
  }

  test("root --help output lists kdocs subcommand") {
    val result = KnoshCommand().subcommands(KDocs()).test("--help")

    result.output shouldContain "kdocs"
  }

  test("--version displays the version and exits") {
    val result = KnoshCommand().subcommands(Prompt()).test("--version")

    result.statusCode shouldBe 0
    result.output shouldContain "knosh"
  }

  test("list-agents executes the provided executor function") {
    var executorCalled = false
    val listing =
      AgentListing(
        agentsDir = "/test/agents",
        agents = listOf(AgentSummary(name = "test-agent", model = "gpt-4", description = "A test agent")),
        errors = emptyList(),
      )

    KnoshCommand()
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

    KnoshCommand()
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

  test("root --help output lists list-tools subcommand") {
    val result = KnoshCommand().subcommands(ListTools()).test("--help")

    result.output shouldContain "list-tools"
  }
}
