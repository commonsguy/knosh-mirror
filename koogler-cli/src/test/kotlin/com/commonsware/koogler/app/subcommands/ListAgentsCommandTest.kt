package com.commonsware.koogler.app.subcommands

import com.commonsware.koogler.api.AgentError
import com.commonsware.koogler.api.AgentListing
import com.commonsware.koogler.api.AgentSummary
import com.github.ajalt.clikt.command.test
import de.infix.testBalloon.framework.core.testSuite
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain

internal fun testListAgents(listing: AgentListing): ListAgents {
  return ListAgents(executor = { listing })
}

val ListAgentsCommandTest by testSuite {
  test("list-agents --help exits with code 0") {
    val result = ListAgents().test("--help")

    result.statusCode shouldBe 0
  }

  test("list-agents prints agents directory") {
    val listing = AgentListing(agentsDir = "~/.config/koogler/agents", agents = emptyList())
    val result = testListAgents(listing).test("")

    result.output shouldContain "~/.config/koogler/agents"
  }

  test("list-agents prints no-agents message when list is empty") {
    val listing = AgentListing(agentsDir = "~/.config/koogler/agents", agents = emptyList())
    val result = testListAgents(listing).test("")

    result.output shouldContain "No agents defined"
  }

  test("list-agents prints agent name") {
    val listing =
      AgentListing(
        agentsDir = "~/.config/koogler/agents",
        agents = listOf(AgentSummary(name = "my-agent", description = null, model = "ollama/llama3.2")),
      )
    val result = testListAgents(listing).test("")

    result.output shouldContain "my-agent"
  }

  test("list-agents prints agent model") {
    val listing =
      AgentListing(
        agentsDir = "~/.config/koogler/agents",
        agents = listOf(AgentSummary(name = "my-agent", description = null, model = "ollama/llama3.2")),
      )
    val result = testListAgents(listing).test("")

    result.output shouldContain "ollama/llama3.2"
  }

  test("list-agents prints agent description when present") {
    val listing =
      AgentListing(
        agentsDir = "~/.config/koogler/agents",
        agents =
          listOf(AgentSummary(name = "my-agent", description = "Does something useful", model = "ollama/llama3.2")),
      )
    val result = testListAgents(listing).test("")

    result.output shouldContain "Does something useful"
  }

  test("list-agents does not print description line when absent") {
    val listing =
      AgentListing(
        agentsDir = "~/.config/koogler/agents",
        agents = listOf(AgentSummary(name = "my-agent", description = null, model = "ollama/llama3.2")),
      )
    val result = testListAgents(listing).test("")

    result.output shouldContain "my-agent"
    result.output shouldContain "ollama/llama3.2"
    result.output.contains("Description:") shouldBe false
  }

  test("list-agents exits with code 0") {
    val listing = AgentListing(agentsDir = "~/agents", agents = emptyList())
    val result = testListAgents(listing).test("")

    result.statusCode shouldBe 0
  }

  test("list-agents prints error for agent with parse error") {
    val listing =
      AgentListing(
        agentsDir = "~/agents",
        agents = emptyList(),
        errors =
          listOf(
            AgentError(
              name = "bad-agent",
              message = "Failed to parse YAML frontmatter (hint: values containing ':' must be quoted)",
            )
          ),
      )
    val result = testListAgents(listing).test("")

    result.output shouldContain "bad-agent"
    result.output shouldContain "Error"
  }

  test("list-agents prints error message content") {
    val listing =
      AgentListing(
        agentsDir = "~/agents",
        agents = emptyList(),
        errors =
          listOf(
            AgentError(
              name = "bad-agent",
              message = "Failed to parse YAML frontmatter (hint: values containing ':' must be quoted)",
            )
          ),
      )
    val result = testListAgents(listing).test("")

    result.output shouldContain "quoted"
  }

  test("list-agents does not print no-agents message when there are only errors") {
    val listing =
      AgentListing(
        agentsDir = "~/agents",
        agents = emptyList(),
        errors = listOf(AgentError(name = "bad-agent", message = "some error")),
      )
    val result = testListAgents(listing).test("")

    result.output.contains("No agents defined") shouldBe false
  }

  test("list-agents prints both valid agent and error when both are present") {
    val listing =
      AgentListing(
        agentsDir = "~/agents",
        agents = listOf(AgentSummary(name = "good-agent", description = null, model = "ollama/llama3.2")),
        errors = listOf(AgentError(name = "bad-agent", message = "some parse error")),
      )
    val result = testListAgents(listing).test("")

    result.output shouldContain "good-agent"
    result.output shouldContain "bad-agent"
    result.output shouldContain "some parse error"
  }

  test("list-agents executes the provided executor function") {
    var executorCalled = false
    val listing =
      AgentListing(
        agentsDir = "/test/agents",
        agents = listOf(AgentSummary(name = "test-agent", model = "gpt-4", description = "A test agent")),
        errors = emptyList(),
      )

    ListAgents(
        executor = {
          executorCalled = true
          listing
        }
      )
      .test("")

    executorCalled shouldBe true
  }
}
