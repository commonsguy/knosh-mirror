package com.commonsware.knosh.app

import com.commonsware.knosh.api.AgentRunConfig
import com.commonsware.knosh.commands.CommandSpec
import com.github.ajalt.clikt.command.test
import de.infix.testBalloon.framework.core.testSuite
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.string.shouldContain
import kotlinx.coroutines.CoroutineScope

val FilePromptedCommandTest by testSuite {
  val sampleCommand = CommandSpec("review", "Review changes", "code-reviewer", "Please review my code.")

  test("runs with default agent from CommandSpec when --agentId not supplied") {
    var capturedAgent: String? = null
    var capturedPrompt: String? = null

    val cmd =
      FilePromptedCommand(
        command = sampleCommand,
        executor = { prompt, agentId, _: CoroutineScope, _: AgentRunConfig ->
          capturedPrompt = prompt
          capturedAgent = agentId
          "ok"
        },
      )
    cmd.test("")

    capturedAgent shouldBe "code-reviewer"
    capturedPrompt shouldBe "Please review my code."
  }

  test("--agentId overrides the default") {
    var capturedAgent: String? = null

    FilePromptedCommand(
        command = sampleCommand,
        executor = { _, agentId, _: CoroutineScope, _: AgentRunConfig ->
          capturedAgent = agentId
          "ok"
        },
      )
      .test("--agentId other-agent")

    capturedAgent shouldBe "other-agent"
  }

  test("trailing positional argument produces UsageError") {
    val result =
      FilePromptedCommand(command = sampleCommand, executor = { _, _, _: CoroutineScope, _: AgentRunConfig -> "ok" })
        .test("extra")

    result.statusCode shouldNotBe 0
  }

  test("--help uses the CommandSpec description as help text") {
    val result =
      FilePromptedCommand(command = sampleCommand, executor = { _, _, _: CoroutineScope, _: AgentRunConfig -> "ok" })
        .test("--help")

    result.output shouldContain "Review changes"
  }

  test("--help still works when description is null") {
    val noDesc = CommandSpec("foo", null, "agent-a", "body")
    val result =
      FilePromptedCommand(command = noDesc, executor = { _, _, _: CoroutineScope, _: AgentRunConfig -> "ok" })
        .test("--help")

    result.statusCode shouldBe 0
  }

  test("prints the executor's response") {
    val result =
      FilePromptedCommand(
          command = sampleCommand,
          executor = { _, _, _: CoroutineScope, _: AgentRunConfig -> "the response" },
        )
        .test("")

    result.output shouldContain "the response"
  }
}
