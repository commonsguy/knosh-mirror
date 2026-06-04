package com.commonsware.knosh.app

import com.commonsware.knosh.api.AgentRunConfig
import com.commonsware.knosh.commands.CommandOptionSpec
import com.commonsware.knosh.commands.CommandSpec
import com.commonsware.knosh.commands.OptionType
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

  test("trailing positional arguments are collected without error") {
    val result =
      FilePromptedCommand(command = sampleCommand, executor = { _, _, _: CoroutineScope, _: AgentRunConfig -> "ok" })
        .test("extra1 extra2")

    result.statusCode shouldBe 0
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

  test("default sinkFactory is used when no override is supplied") {
    val cmd =
      FilePromptedCommand(command = sampleCommand, executor = { _, _, _: CoroutineScope, _: AgentRunConfig -> "ok" })

    val result = cmd.test("")

    result.statusCode shouldBe 0
  }

  test("command with file option accepts a bare filename with no parent directory") {
    val cmd =
      CommandSpec(
        "cmd",
        null,
        "code-reviewer",
        "body",
        options = listOf(CommandOptionSpec("output", null, OptionType.FileType, required = false, multiple = false)),
      )

    val result =
      FilePromptedCommand(command = cmd, executor = { _, _, _: CoroutineScope, _: AgentRunConfig -> "ok" })
        .test("--output out.txt")

    result.statusCode shouldBe 0
  }

  test("command with string option accepts the value") {
    val cmd =
      CommandSpec(
        "cmd",
        null,
        "code-reviewer",
        "body",
        options =
          listOf(
            CommandOptionSpec("format", "Output format", OptionType.StringType, required = false, multiple = false)
          ),
      )

    val result =
      FilePromptedCommand(command = cmd, executor = { _, _, _: CoroutineScope, _: AgentRunConfig -> "ok" })
        .test("--format json")

    result.statusCode shouldBe 0
  }

  test("command with required string option fails when option is missing") {
    val cmd =
      CommandSpec(
        "cmd",
        null,
        "code-reviewer",
        "body",
        options = listOf(CommandOptionSpec("format", null, OptionType.StringType, required = true, multiple = false)),
      )

    val result =
      FilePromptedCommand(command = cmd, executor = { _, _, _: CoroutineScope, _: AgentRunConfig -> "ok" }).test("")

    result.statusCode shouldNotBe 0
  }

  test("command with int option accepts an integer value") {
    val cmd =
      CommandSpec(
        "cmd",
        null,
        "code-reviewer",
        "body",
        options = listOf(CommandOptionSpec("count", null, OptionType.IntType, required = false, multiple = false)),
      )

    val result =
      FilePromptedCommand(command = cmd, executor = { _, _, _: CoroutineScope, _: AgentRunConfig -> "ok" })
        .test("--count 5")

    result.statusCode shouldBe 0
  }

  test("command with int option rejects a non-integer value") {
    val cmd =
      CommandSpec(
        "cmd",
        null,
        "code-reviewer",
        "body",
        options = listOf(CommandOptionSpec("count", null, OptionType.IntType, required = false, multiple = false)),
      )

    val result =
      FilePromptedCommand(command = cmd, executor = { _, _, _: CoroutineScope, _: AgentRunConfig -> "ok" })
        .test("--count abc")

    result.statusCode shouldNotBe 0
  }

  test("command with float option accepts a decimal value") {
    val cmd =
      CommandSpec(
        "cmd",
        null,
        "code-reviewer",
        "body",
        options = listOf(CommandOptionSpec("ratio", null, OptionType.FloatType, required = false, multiple = false)),
      )

    val result =
      FilePromptedCommand(command = cmd, executor = { _, _, _: CoroutineScope, _: AgentRunConfig -> "ok" })
        .test("--ratio 0.5")

    result.statusCode shouldBe 0
  }

  test("command with boolean flag option accepts the flag") {
    val cmd =
      CommandSpec(
        "cmd",
        null,
        "code-reviewer",
        "body",
        options =
          listOf(CommandOptionSpec("verbose", null, OptionType.BooleanFlagType, required = false, multiple = false)),
      )

    val result =
      FilePromptedCommand(command = cmd, executor = { _, _, _: CoroutineScope, _: AgentRunConfig -> "ok" })
        .test("--verbose")

    result.statusCode shouldBe 0
  }

  test("command with boolean flag option succeeds when flag is absent") {
    val cmd =
      CommandSpec(
        "cmd",
        null,
        "code-reviewer",
        "body",
        options =
          listOf(CommandOptionSpec("verbose", null, OptionType.BooleanFlagType, required = false, multiple = false)),
      )

    val result =
      FilePromptedCommand(command = cmd, executor = { _, _, _: CoroutineScope, _: AgentRunConfig -> "ok" }).test("")

    result.statusCode shouldBe 0
  }

  test("command with choice option accepts a valid choice") {
    val cmd =
      CommandSpec(
        "cmd",
        null,
        "code-reviewer",
        "body",
        options =
          listOf(
            CommandOptionSpec(
              "color",
              null,
              OptionType.ChoiceType(listOf("red", "green", "blue")),
              required = false,
              multiple = false,
            )
          ),
      )

    val result =
      FilePromptedCommand(command = cmd, executor = { _, _, _: CoroutineScope, _: AgentRunConfig -> "ok" })
        .test("--color red")

    result.statusCode shouldBe 0
  }

  test("command with choice option rejects an invalid value") {
    val cmd =
      CommandSpec(
        "cmd",
        null,
        "code-reviewer",
        "body",
        options =
          listOf(
            CommandOptionSpec(
              "color",
              null,
              OptionType.ChoiceType(listOf("red", "green", "blue")),
              required = false,
              multiple = false,
            )
          ),
      )

    val result =
      FilePromptedCommand(command = cmd, executor = { _, _, _: CoroutineScope, _: AgentRunConfig -> "ok" })
        .test("--color purple")

    result.statusCode shouldNotBe 0
  }

  test("command with multiple string option accepts repeated values") {
    val cmd =
      CommandSpec(
        "cmd",
        null,
        "code-reviewer",
        "body",
        options = listOf(CommandOptionSpec("tag", null, OptionType.StringType, required = false, multiple = true)),
      )

    val result =
      FilePromptedCommand(command = cmd, executor = { _, _, _: CoroutineScope, _: AgentRunConfig -> "ok" })
        .test("--tag foo --tag bar")

    result.statusCode shouldBe 0
  }

  test("command with file option accepts a path whose parent exists") {
    val result =
      FilePromptedCommand(
          command =
            CommandSpec(
              "cmd",
              null,
              "code-reviewer",
              "body",
              options =
                listOf(CommandOptionSpec("output", null, OptionType.FileType, required = false, multiple = false)),
            ),
          executor = { _, _, _: CoroutineScope, _: AgentRunConfig -> "ok" },
        )
        .test("--output /tmp/out.txt")

    result.statusCode shouldBe 0
  }

  test("command with file option rejects a path whose parent does not exist") {
    val result =
      FilePromptedCommand(
          command =
            CommandSpec(
              "cmd",
              null,
              "code-reviewer",
              "body",
              options =
                listOf(CommandOptionSpec("output", null, OptionType.FileType, required = false, multiple = false)),
            ),
          executor = { _, _, _: CoroutineScope, _: AgentRunConfig -> "ok" },
        )
        .test("--output /nonexistent-knosh-test-dir/out.txt")

    result.statusCode shouldNotBe 0
  }
}
