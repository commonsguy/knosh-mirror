package com.commonsware.knosh.app

import com.commonsware.knosh.agents.AgentRunConfig
import com.commonsware.knosh.agents.AgentRunMetrics
import com.commonsware.knosh.agents.AgentStatus
import com.commonsware.knosh.api.PromptRunConfig
import com.commonsware.knosh.commands.CommandOptionSpec
import com.commonsware.knosh.commands.CommandSpec
import com.commonsware.knosh.commands.OptionType
import com.commonsware.knosh.common.ToolPermission
import com.github.ajalt.clikt.command.test
import de.infix.testBalloon.framework.core.testSuite
import io.kotest.matchers.ints.shouldBeLessThanOrEqual
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import okio.Path.Companion.toPath
import okio.fakefilesystem.FakeFileSystem

val FilePromptedCommandTest by testSuite {
  val sampleCommand = CommandSpec("review", "Review changes", "code-reviewer", "Please review my code.")

  test("defaultAgentId is used when --agentId and command.agentId are both null") {
    var capturedAgent: String? = null
    val spec = CommandSpec(name = "plan", description = null, agentId = null, promptBody = "body")

    FilePromptedCommand(
        command = spec,
        defaultAgentId = "config-default",
        executor = { _, agentId, _: CoroutineScope, _: AgentRunConfig, _: PromptRunConfig, _, _, _ ->
          capturedAgent = agentId
          "ok"
        },
        mcpSessionsOpener = testMcpSessionsOpener,
        mcpSessionsCloser = testMcpSessionsCloser,
      )
      .test("")

    capturedAgent shouldBe "config-default"
  }

  test("--agentId overrides defaultAgentId for file command") {
    var capturedAgent: String? = null
    val spec = CommandSpec(name = "plan", description = null, agentId = null, promptBody = "body")

    FilePromptedCommand(
        command = spec,
        defaultAgentId = "config-default",
        executor = { _, agentId, _: CoroutineScope, _: AgentRunConfig, _: PromptRunConfig, _, _, _ ->
          capturedAgent = agentId
          "ok"
        },
        mcpSessionsOpener = testMcpSessionsOpener,
        mcpSessionsCloser = testMcpSessionsCloser,
      )
      .test("--agentId cli-override")

    capturedAgent shouldBe "cli-override"
  }

  test("command.agentId takes precedence over defaultAgentId") {
    var capturedAgent: String? = null

    FilePromptedCommand(
        command = sampleCommand,
        defaultAgentId = "config-default",
        executor = { _, agentId, _: CoroutineScope, _: AgentRunConfig, _: PromptRunConfig, _, _, _ ->
          capturedAgent = agentId
          "ok"
        },
        mcpSessionsOpener = testMcpSessionsOpener,
        mcpSessionsCloser = testMcpSessionsCloser,
      )
      .test("")

    capturedAgent shouldBe "code-reviewer"
  }

  test("runs with default agent from CommandSpec when --agentId not supplied") {
    var capturedAgent: String? = null
    var capturedPrompt: String? = null

    val cmd =
      FilePromptedCommand(
        command = sampleCommand,
        executor = { prompt, agentId, _: CoroutineScope, _: AgentRunConfig, _: PromptRunConfig, _, _, _ ->
          capturedPrompt = prompt
          capturedAgent = agentId
          "ok"
        },
        mcpSessionsOpener = testMcpSessionsOpener,
        mcpSessionsCloser = testMcpSessionsCloser,
      )

    cmd.test("")

    capturedAgent shouldBe "code-reviewer"
    capturedPrompt shouldBe "Please review my code."
  }

  test("fails with usage error when CommandSpec.agentId is null and --agentId is omitted") {
    val spec = CommandSpec(name = "review-plan", description = null, agentId = null, promptBody = "body")

    val result =
      FilePromptedCommand(
          command = spec,
          executor = { _, _, _: CoroutineScope, _: AgentRunConfig, _: PromptRunConfig, _, _, _ -> "ok" },
          mcpSessionsOpener = testMcpSessionsOpener,
          mcpSessionsCloser = testMcpSessionsCloser,
        )
        .test("")

    result.statusCode shouldNotBe 0
    result.output shouldContain "--agentId"
    result.output shouldContain "review-plan"
    result.output shouldContain "does not declare an 'agent'"
  }

  test("uses --agentId when CommandSpec.agentId is null and --agentId is supplied") {
    var capturedAgent: String? = null
    val spec = CommandSpec(name = "review-plan", description = null, agentId = null, promptBody = "body")

    FilePromptedCommand(
        command = spec,
        executor = { _, agentId, _: CoroutineScope, _: AgentRunConfig, _: PromptRunConfig, _, _, _ ->
          capturedAgent = agentId
          "ok"
        },
        mcpSessionsOpener = testMcpSessionsOpener,
        mcpSessionsCloser = testMcpSessionsCloser,
      )
      .test("--agentId chosen-agent")

    capturedAgent shouldBe "chosen-agent"
  }

  test("--help mentions that --agentId is required when CommandSpec.agentId is null") {
    val spec = CommandSpec(name = "review-plan", description = null, agentId = null, promptBody = "body")

    val result =
      FilePromptedCommand(
          command = spec,
          executor = { _, _, _: CoroutineScope, _: AgentRunConfig, _: PromptRunConfig, _, _, _ -> "ok" },
          mcpSessionsOpener = testMcpSessionsOpener,
          mcpSessionsCloser = testMcpSessionsCloser,
        )
        .test("--help")

    result.statusCode shouldBe 0
    result.output shouldContain "review-plan"
    result.output shouldContain "does not declare an 'agent'"
  }

  test("--agentId overrides the default") {
    var capturedAgent: String? = null

    FilePromptedCommand(
        command = sampleCommand,
        executor = { _, agentId, _: CoroutineScope, _: AgentRunConfig, _: PromptRunConfig, _, _, _ ->
          capturedAgent = agentId
          "ok"
        },
        mcpSessionsOpener = testMcpSessionsOpener,
        mcpSessionsCloser = testMcpSessionsCloser,
      )
      .test("--agentId other-agent")

    capturedAgent shouldBe "other-agent"
  }

  test("trailing positional arguments are collected without error") {
    val result =
      FilePromptedCommand(
          command = sampleCommand,
          executor = { _, _, _: CoroutineScope, _: AgentRunConfig, _: PromptRunConfig, _, _, _ -> "ok" },
          mcpSessionsOpener = testMcpSessionsOpener,
          mcpSessionsCloser = testMcpSessionsCloser,
        )
        .test("extra1 extra2")

    result.statusCode shouldBe 0
  }

  test("--help uses the CommandSpec description as help text") {
    val result =
      FilePromptedCommand(
          command = sampleCommand,
          executor = { _, _, _: CoroutineScope, _: AgentRunConfig, _: PromptRunConfig, _, _, _ -> "ok" },
          mcpSessionsOpener = testMcpSessionsOpener,
          mcpSessionsCloser = testMcpSessionsCloser,
        )
        .test("--help")

    result.output shouldContain "Review changes"
  }

  test("--help still works when description is null") {
    val noDesc = CommandSpec("foo", null, "agent-a", "body")
    val result =
      FilePromptedCommand(
          command = noDesc,
          executor = { _, _, _: CoroutineScope, _: AgentRunConfig, _: PromptRunConfig, _, _, _ -> "ok" },
          mcpSessionsOpener = testMcpSessionsOpener,
          mcpSessionsCloser = testMcpSessionsCloser,
        )
        .test("--help")

    result.statusCode shouldBe 0
  }

  test("prints the executor's response") {
    val result =
      FilePromptedCommand(
          command = sampleCommand,
          executor = { _, _, _: CoroutineScope, _: AgentRunConfig, _: PromptRunConfig, _, _, _ -> "the response" },
          mcpSessionsOpener = testMcpSessionsOpener,
          mcpSessionsCloser = testMcpSessionsCloser,
        )
        .test("")

    result.output shouldContain "the response"
  }

  test("default sinkFactory is used when no override is supplied") {
    val cmd =
      FilePromptedCommand(
        command = sampleCommand,
        executor = { _, _, _: CoroutineScope, _: AgentRunConfig, _: PromptRunConfig, _, _, _ -> "ok" },
        mcpSessionsOpener = testMcpSessionsOpener,
        mcpSessionsCloser = testMcpSessionsCloser,
      )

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
    val filePromptedCommand =
      FilePromptedCommand(
        command = cmd,
        executor = { _, _, _: CoroutineScope, _: AgentRunConfig, _: PromptRunConfig, _, _, _ -> "ok" },
        mcpSessionsOpener = testMcpSessionsOpener,
        mcpSessionsCloser = testMcpSessionsCloser,
      )

    val result = filePromptedCommand.test("--output out.txt")

    result.statusCode shouldBe 0
    filePromptedCommand.optionDelegates.keys shouldBe setOf("output")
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
      FilePromptedCommand(
          command = cmd,
          executor = { _, _, _: CoroutineScope, _: AgentRunConfig, _: PromptRunConfig, _, _, _ -> "ok" },
          mcpSessionsOpener = testMcpSessionsOpener,
          mcpSessionsCloser = testMcpSessionsCloser,
        )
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
      FilePromptedCommand(
          command = cmd,
          executor = { _, _, _: CoroutineScope, _: AgentRunConfig, _: PromptRunConfig, _, _, _ -> "ok" },
          mcpSessionsOpener = testMcpSessionsOpener,
          mcpSessionsCloser = testMcpSessionsCloser,
        )
        .test("")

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
      FilePromptedCommand(
          command = cmd,
          executor = { _, _, _: CoroutineScope, _: AgentRunConfig, _: PromptRunConfig, _, _, _ -> "ok" },
          mcpSessionsOpener = testMcpSessionsOpener,
          mcpSessionsCloser = testMcpSessionsCloser,
        )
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
      FilePromptedCommand(
          command = cmd,
          executor = { _, _, _: CoroutineScope, _: AgentRunConfig, _: PromptRunConfig, _, _, _ -> "ok" },
          mcpSessionsOpener = testMcpSessionsOpener,
          mcpSessionsCloser = testMcpSessionsCloser,
        )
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
      FilePromptedCommand(
          command = cmd,
          executor = { _, _, _: CoroutineScope, _: AgentRunConfig, _: PromptRunConfig, _, _, _ -> "ok" },
          mcpSessionsOpener = testMcpSessionsOpener,
          mcpSessionsCloser = testMcpSessionsCloser,
        )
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
      FilePromptedCommand(
          command = cmd,
          executor = { _, _, _: CoroutineScope, _: AgentRunConfig, _: PromptRunConfig, _, _, _ -> "ok" },
          mcpSessionsOpener = testMcpSessionsOpener,
          mcpSessionsCloser = testMcpSessionsCloser,
        )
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
      FilePromptedCommand(
          command = cmd,
          executor = { _, _, _: CoroutineScope, _: AgentRunConfig, _: PromptRunConfig, _, _, _ -> "ok" },
          mcpSessionsOpener = testMcpSessionsOpener,
          mcpSessionsCloser = testMcpSessionsCloser,
        )
        .test("")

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
      FilePromptedCommand(
          command = cmd,
          executor = { _, _, _: CoroutineScope, _: AgentRunConfig, _: PromptRunConfig, _, _, _ -> "ok" },
          mcpSessionsOpener = testMcpSessionsOpener,
          mcpSessionsCloser = testMcpSessionsCloser,
        )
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
      FilePromptedCommand(
          command = cmd,
          executor = { _, _, _: CoroutineScope, _: AgentRunConfig, _: PromptRunConfig, _, _, _ -> "ok" },
          mcpSessionsOpener = testMcpSessionsOpener,
          mcpSessionsCloser = testMcpSessionsCloser,
        )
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
      FilePromptedCommand(
          command = cmd,
          executor = { _, _, _: CoroutineScope, _: AgentRunConfig, _: PromptRunConfig, _, _, _ -> "ok" },
          mcpSessionsOpener = testMcpSessionsOpener,
          mcpSessionsCloser = testMcpSessionsCloser,
        )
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
          executor = { _, _, _: CoroutineScope, _: AgentRunConfig, _: PromptRunConfig, _, _, _ -> "ok" },
          mcpSessionsOpener = testMcpSessionsOpener,
          mcpSessionsCloser = testMcpSessionsCloser,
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
          executor = { _, _, _: CoroutineScope, _: AgentRunConfig, _: PromptRunConfig, _, _, _ -> "ok" },
          mcpSessionsOpener = testMcpSessionsOpener,
          mcpSessionsCloser = testMcpSessionsCloser,
        )
        .test("--output /nonexistent-knosh-test-dir/out.txt")

    result.statusCode shouldNotBe 0
  }

  // --- Mustache interpolation tests ---

  test("required string option value is interpolated into template") {
    var capturedPrompt: String? = null
    val cmd =
      CommandSpec(
        "cmd",
        null,
        "code-reviewer",
        "Hello {{ name }}",
        options = listOf(CommandOptionSpec("name", null, OptionType.StringType, required = true, multiple = false)),
      )

    FilePromptedCommand(
        command = cmd,
        executor = { prompt, _, _: CoroutineScope, _: AgentRunConfig, _: PromptRunConfig, _, _, _ ->
          capturedPrompt = prompt
          "ok"
        },
        mcpSessionsOpener = testMcpSessionsOpener,
        mcpSessionsCloser = testMcpSessionsCloser,
      )
      .test("--name Alice")

    capturedPrompt shouldBe "Hello Alice"
  }

  test("absent optional string option renders empty in template") {
    var capturedPrompt: String? = null
    val cmd =
      CommandSpec(
        "cmd",
        null,
        "code-reviewer",
        "Value: {{ name }}",
        options = listOf(CommandOptionSpec("name", null, OptionType.StringType, required = false, multiple = false)),
      )

    FilePromptedCommand(
        command = cmd,
        executor = { prompt, _, _: CoroutineScope, _: AgentRunConfig, _: PromptRunConfig, _, _, _ ->
          capturedPrompt = prompt
          "ok"
        },
        mcpSessionsOpener = testMcpSessionsOpener,
        mcpSessionsCloser = testMcpSessionsCloser,
      )
      .test("")

    capturedPrompt shouldBe "Value: "
  }

  test("required int option value is interpolated into template") {
    var capturedPrompt: String? = null
    val cmd =
      CommandSpec(
        "cmd",
        null,
        "code-reviewer",
        "Count: {{ count }}",
        options = listOf(CommandOptionSpec("count", null, OptionType.IntType, required = true, multiple = false)),
      )

    FilePromptedCommand(
        command = cmd,
        executor = { prompt, _, _: CoroutineScope, _: AgentRunConfig, _: PromptRunConfig, _, _, _ ->
          capturedPrompt = prompt
          "ok"
        },
        mcpSessionsOpener = testMcpSessionsOpener,
        mcpSessionsCloser = testMcpSessionsCloser,
      )
      .test("--count 42")

    capturedPrompt shouldBe "Count: 42"
  }

  test("absent optional int option renders empty in template") {
    var capturedPrompt: String? = null
    val cmd =
      CommandSpec(
        "cmd",
        null,
        "code-reviewer",
        "Count: {{ count }}",
        options = listOf(CommandOptionSpec("count", null, OptionType.IntType, required = false, multiple = false)),
      )

    FilePromptedCommand(
        command = cmd,
        executor = { prompt, _, _: CoroutineScope, _: AgentRunConfig, _: PromptRunConfig, _, _, _ ->
          capturedPrompt = prompt
          "ok"
        },
        mcpSessionsOpener = testMcpSessionsOpener,
        mcpSessionsCloser = testMcpSessionsCloser,
      )
      .test("")

    capturedPrompt shouldBe "Count: "
  }

  test("required float option value is interpolated into template") {
    var capturedPrompt: String? = null
    val cmd =
      CommandSpec(
        "cmd",
        null,
        "code-reviewer",
        "Ratio: {{ ratio }}",
        options = listOf(CommandOptionSpec("ratio", null, OptionType.FloatType, required = true, multiple = false)),
      )

    FilePromptedCommand(
        command = cmd,
        executor = { prompt, _, _: CoroutineScope, _: AgentRunConfig, _: PromptRunConfig, _, _, _ ->
          capturedPrompt = prompt
          "ok"
        },
        mcpSessionsOpener = testMcpSessionsOpener,
        mcpSessionsCloser = testMcpSessionsCloser,
      )
      .test("--ratio 0.5")

    capturedPrompt shouldBe "Ratio: 0.5"
  }

  test("absent optional float option renders empty in template") {
    var capturedPrompt: String? = null
    val cmd =
      CommandSpec(
        "cmd",
        null,
        "code-reviewer",
        "Ratio: {{ ratio }}",
        options = listOf(CommandOptionSpec("ratio", null, OptionType.FloatType, required = false, multiple = false)),
      )

    FilePromptedCommand(
        command = cmd,
        executor = { prompt, _, _: CoroutineScope, _: AgentRunConfig, _: PromptRunConfig, _, _, _ ->
          capturedPrompt = prompt
          "ok"
        },
        mcpSessionsOpener = testMcpSessionsOpener,
        mcpSessionsCloser = testMcpSessionsCloser,
      )
      .test("")

    capturedPrompt shouldBe "Ratio: "
  }

  test("boolean flag present enables section in template") {
    var capturedPrompt: String? = null
    val cmd =
      CommandSpec(
        "cmd",
        null,
        "code-reviewer",
        "{{#verbose}}verbose on{{/verbose}}",
        options =
          listOf(CommandOptionSpec("verbose", null, OptionType.BooleanFlagType, required = false, multiple = false)),
      )

    FilePromptedCommand(
        command = cmd,
        executor = { prompt, _, _: CoroutineScope, _: AgentRunConfig, _: PromptRunConfig, _, _, _ ->
          capturedPrompt = prompt
          "ok"
        },
        mcpSessionsOpener = testMcpSessionsOpener,
        mcpSessionsCloser = testMcpSessionsCloser,
      )
      .test("--verbose")

    capturedPrompt shouldBe "verbose on"
  }

  test("boolean flag absent suppresses section in template") {
    var capturedPrompt: String? = null
    val cmd =
      CommandSpec(
        "cmd",
        null,
        "code-reviewer",
        "{{#verbose}}verbose on{{/verbose}}",
        options =
          listOf(CommandOptionSpec("verbose", null, OptionType.BooleanFlagType, required = false, multiple = false)),
      )

    FilePromptedCommand(
        command = cmd,
        executor = { prompt, _, _: CoroutineScope, _: AgentRunConfig, _: PromptRunConfig, _, _, _ ->
          capturedPrompt = prompt
          "ok"
        },
        mcpSessionsOpener = testMcpSessionsOpener,
        mcpSessionsCloser = testMcpSessionsCloser,
      )
      .test("")

    capturedPrompt shouldBe ""
  }

  test("choice option value is interpolated into template") {
    var capturedPrompt: String? = null
    val cmd =
      CommandSpec(
        "cmd",
        null,
        "code-reviewer",
        "Color: {{ color }}",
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

    FilePromptedCommand(
        command = cmd,
        executor = { prompt, _, _: CoroutineScope, _: AgentRunConfig, _: PromptRunConfig, _, _, _ ->
          capturedPrompt = prompt
          "ok"
        },
        mcpSessionsOpener = testMcpSessionsOpener,
        mcpSessionsCloser = testMcpSessionsCloser,
      )
      .test("--color red")

    capturedPrompt shouldBe "Color: red"
  }

  test("file option value is interpolated into template") {
    var capturedPrompt: String? = null
    val cmd =
      CommandSpec(
        "cmd",
        null,
        "code-reviewer",
        "File: {{ output }}",
        options = listOf(CommandOptionSpec("output", null, OptionType.FileType, required = false, multiple = false)),
      )

    FilePromptedCommand(
        command = cmd,
        executor = { prompt, _, _: CoroutineScope, _: AgentRunConfig, _: PromptRunConfig, _, _, _ ->
          capturedPrompt = prompt
          "ok"
        },
        mcpSessionsOpener = testMcpSessionsOpener,
        mcpSessionsCloser = testMcpSessionsCloser,
      )
      .test("--output out.txt")

    capturedPrompt shouldBe "File: out.txt"
  }

  // --- Multiple-option cross-product tests ---

  test("no multiple options and no extraArgs renders exactly once") {
    val prompts = mutableListOf<String>()
    val cmd = CommandSpec("cmd", null, "code-reviewer", "Hello")

    FilePromptedCommand(
        command = cmd,
        executor = { prompt, _, _: CoroutineScope, _: AgentRunConfig, _: PromptRunConfig, _, _, _ ->
          prompts += prompt
          "ok"
        },
        mcpSessionsOpener = testMcpSessionsOpener,
        mcpSessionsCloser = testMcpSessionsCloser,
      )
      .test("")

    prompts shouldBe listOf("Hello")
  }

  test("extraArgs alone drives iteration when no other multiple options exist") {
    val prompts = mutableListOf<String>()
    val cmd = CommandSpec("cmd", null, "code-reviewer", "Arg: {{ __extra }}")

    FilePromptedCommand(
        command = cmd,
        executor = { prompt, _, _: CoroutineScope, _: AgentRunConfig, _: PromptRunConfig, _, _, _ ->
          prompts += prompt
          "ok"
        },
        mcpSessionsOpener = testMcpSessionsOpener,
        mcpSessionsCloser = testMcpSessionsCloser,
      )
      .test("alpha beta")

    prompts shouldBe listOf("Arg: alpha", "Arg: beta")
  }

  test("single multiple option iterates over its supplied values") {
    val prompts = mutableListOf<String>()
    val cmd =
      CommandSpec(
        "cmd",
        null,
        "code-reviewer",
        "Tag: {{ tag }}",
        options = listOf(CommandOptionSpec("tag", null, OptionType.StringType, required = false, multiple = true)),
      )

    FilePromptedCommand(
        command = cmd,
        executor = { prompt, _, _: CoroutineScope, _: AgentRunConfig, _: PromptRunConfig, _, _, _ ->
          prompts += prompt
          "ok"
        },
        mcpSessionsOpener = testMcpSessionsOpener,
        mcpSessionsCloser = testMcpSessionsCloser,
      )
      .test("--tag foo --tag bar --tag baz")

    prompts shouldBe listOf("Tag: foo", "Tag: bar", "Tag: baz")
  }

  test("single multiple option with one supplied value renders once") {
    val prompts = mutableListOf<String>()
    val cmd =
      CommandSpec(
        "cmd",
        null,
        "code-reviewer",
        "Tag: {{ tag }}",
        options = listOf(CommandOptionSpec("tag", null, OptionType.StringType, required = false, multiple = true)),
      )

    FilePromptedCommand(
        command = cmd,
        executor = { prompt, _, _: CoroutineScope, _: AgentRunConfig, _: PromptRunConfig, _, _, _ ->
          prompts += prompt
          "ok"
        },
        mcpSessionsOpener = testMcpSessionsOpener,
        mcpSessionsCloser = testMcpSessionsCloser,
      )
      .test("--tag foo")

    prompts shouldBe listOf("Tag: foo")
  }

  test("single multiple option with zero supplied values renders once with empty interpolation") {
    val prompts = mutableListOf<String>()
    val cmd =
      CommandSpec(
        "cmd",
        null,
        "code-reviewer",
        "Tag: {{ tag }}",
        options = listOf(CommandOptionSpec("tag", null, OptionType.StringType, required = false, multiple = true)),
      )

    FilePromptedCommand(
        command = cmd,
        executor = { prompt, _, _: CoroutineScope, _: AgentRunConfig, _: PromptRunConfig, _, _, _ ->
          prompts += prompt
          "ok"
        },
        mcpSessionsOpener = testMcpSessionsOpener,
        mcpSessionsCloser = testMcpSessionsCloser,
      )
      .test("")

    prompts shouldBe listOf("Tag: ")
  }

  test("two multiple options produce the Cartesian product of their values") {
    val prompts = mutableListOf<String>()
    val cmd =
      CommandSpec(
        "cmd",
        null,
        "code-reviewer",
        "tag={{ tag }} output={{ output }}",
        options =
          listOf(
            CommandOptionSpec("tag", null, OptionType.StringType, required = false, multiple = true),
            CommandOptionSpec("output", null, OptionType.StringType, required = false, multiple = true),
          ),
      )

    FilePromptedCommand(
        command = cmd,
        executor = { prompt, _, _: CoroutineScope, _: AgentRunConfig, _: PromptRunConfig, _, _, _ ->
          prompts += prompt
          "ok"
        },
        mcpSessionsOpener = testMcpSessionsOpener,
        mcpSessionsCloser = testMcpSessionsCloser,
      )
      .test("--tag foo --tag bar --output /tmp/a.txt --output /tmp/b.txt")

    prompts shouldBe
      listOf(
        "tag=foo output=/tmp/a.txt",
        "tag=foo output=/tmp/b.txt",
        "tag=bar output=/tmp/a.txt",
        "tag=bar output=/tmp/b.txt",
      )
  }

  test("multiple option and extraArgs together produce the Cartesian product") {
    val prompts = mutableListOf<String>()
    val cmd =
      CommandSpec(
        "cmd",
        null,
        "code-reviewer",
        "tag={{ tag }} arg={{ __extra }}",
        options = listOf(CommandOptionSpec("tag", null, OptionType.StringType, required = false, multiple = true)),
      )

    FilePromptedCommand(
        command = cmd,
        executor = { prompt, _, _: CoroutineScope, _: AgentRunConfig, _: PromptRunConfig, _, _, _ ->
          prompts += prompt
          "ok"
        },
        mcpSessionsOpener = testMcpSessionsOpener,
        mcpSessionsCloser = testMcpSessionsCloser,
      )
      .test("--tag foo --tag bar alpha beta")

    prompts shouldBe listOf("tag=foo arg=alpha", "tag=foo arg=beta", "tag=bar arg=alpha", "tag=bar arg=beta")
  }

  test("empty multiple option is excluded from the cross-product") {
    val prompts = mutableListOf<String>()
    val cmd =
      CommandSpec(
        "cmd",
        null,
        "code-reviewer",
        "tag={{ tag }} output={{ output }}",
        options =
          listOf(
            CommandOptionSpec("tag", null, OptionType.StringType, required = false, multiple = true),
            CommandOptionSpec("output", null, OptionType.StringType, required = false, multiple = true),
          ),
      )

    FilePromptedCommand(
        command = cmd,
        executor = { prompt, _, _: CoroutineScope, _: AgentRunConfig, _: PromptRunConfig, _, _, _ ->
          prompts += prompt
          "ok"
        },
        mcpSessionsOpener = testMcpSessionsOpener,
        mcpSessionsCloser = testMcpSessionsCloser,
      )
      .test("--tag foo --tag bar")

    prompts shouldBe listOf("tag=foo output=", "tag=bar output=")
  }

  test("scalar options remain bound on every iteration") {
    val prompts = mutableListOf<String>()
    val cmd =
      CommandSpec(
        "cmd",
        null,
        "code-reviewer",
        "fmt={{ format }} tag={{ tag }}",
        options =
          listOf(
            CommandOptionSpec("format", null, OptionType.StringType, required = true, multiple = false),
            CommandOptionSpec("tag", null, OptionType.StringType, required = false, multiple = true),
          ),
      )

    FilePromptedCommand(
        command = cmd,
        executor = { prompt, _, _: CoroutineScope, _: AgentRunConfig, _: PromptRunConfig, _, _, _ ->
          prompts += prompt
          "ok"
        },
        mcpSessionsOpener = testMcpSessionsOpener,
        mcpSessionsCloser = testMcpSessionsCloser,
      )
      .test("--format json --tag foo --tag bar")

    prompts shouldBe listOf("fmt=json tag=foo", "fmt=json tag=bar")
  }

  test("multiple int option values are stringified per iteration") {
    val prompts = mutableListOf<String>()
    val cmd =
      CommandSpec(
        "cmd",
        null,
        "code-reviewer",
        "n={{ n }}",
        options = listOf(CommandOptionSpec("n", null, OptionType.IntType, required = false, multiple = true)),
      )

    FilePromptedCommand(
        command = cmd,
        executor = { prompt, _, _: CoroutineScope, _: AgentRunConfig, _: PromptRunConfig, _, _, _ ->
          prompts += prompt
          "ok"
        },
        mcpSessionsOpener = testMcpSessionsOpener,
        mcpSessionsCloser = testMcpSessionsCloser,
      )
      .test("--n 1 --n 2 --n 3")

    prompts shouldBe listOf("n=1", "n=2", "n=3")
  }

  test("multiple float option values are stringified per iteration") {
    val prompts = mutableListOf<String>()
    val cmd =
      CommandSpec(
        "cmd",
        null,
        "code-reviewer",
        "r={{ r }}",
        options = listOf(CommandOptionSpec("r", null, OptionType.FloatType, required = false, multiple = true)),
      )

    FilePromptedCommand(
        command = cmd,
        executor = { prompt, _, _: CoroutineScope, _: AgentRunConfig, _: PromptRunConfig, _, _, _ ->
          prompts += prompt
          "ok"
        },
        mcpSessionsOpener = testMcpSessionsOpener,
        mcpSessionsCloser = testMcpSessionsCloser,
      )
      .test("--r 1.5 --r 2.5")

    prompts shouldBe listOf("r=1.5", "r=2.5")
  }

  test("file option fails when the parent directory does not exist") {
    val fs = FakeFileSystem()
    val cmd =
      CommandSpec(
        "cmd",
        null,
        "code-reviewer",
        "body",
        options = listOf(CommandOptionSpec("output", null, OptionType.FileType, required = false, multiple = false)),
      )

    val result =
      FilePromptedCommand(
          command = cmd,
          fileSystem = fs,
          executor = { _, _, _: CoroutineScope, _: AgentRunConfig, _: PromptRunConfig, _, _, _ -> "ok" },
          mcpSessionsOpener = testMcpSessionsOpener,
          mcpSessionsCloser = testMcpSessionsCloser,
        )
        .test("--output /missing-dir/out.txt")

    result.statusCode shouldNotBe 0
    result.output shouldContain "parent directory does not exist"
  }

  test("each response is printed separated by a blank line") {
    var i = 0
    val cmd =
      CommandSpec(
        "cmd",
        null,
        "code-reviewer",
        "Tag: {{ tag }}",
        options = listOf(CommandOptionSpec("tag", null, OptionType.StringType, required = false, multiple = true)),
      )

    val result =
      FilePromptedCommand(
          command = cmd,
          executor = { _, _, _: CoroutineScope, _: AgentRunConfig, _: PromptRunConfig, _, _, _ -> "resp${++i}" },
          mcpSessionsOpener = testMcpSessionsOpener,
          mcpSessionsCloser = testMcpSessionsCloser,
        )
        .test("--tag a --tag b --tag c")

    result.output shouldBe "resp1\n\nresp2\n\nresp3\n"
  }

  test("trailingArgsName is used as the template key for extra args") {
    val prompts = mutableListOf<String>()
    val cmd = CommandSpec("cmd", null, "code-reviewer", "File: {{ src }}", trailingArgsName = "src")

    FilePromptedCommand(
        command = cmd,
        executor = { prompt, _, _: CoroutineScope, _: AgentRunConfig, _: PromptRunConfig, _, _, _ ->
          prompts += prompt
          "ok"
        },
        mcpSessionsOpener = testMcpSessionsOpener,
        mcpSessionsCloser = testMcpSessionsCloser,
      )
      .test("alpha beta")

    prompts shouldBe listOf("File: alpha", "File: beta")
  }

  test("__extra is used when trailingArgsName is null") {
    val prompts = mutableListOf<String>()
    val cmd = CommandSpec("cmd", null, "code-reviewer", "Arg: {{ __extra }}")

    FilePromptedCommand(
        command = cmd,
        executor = { prompt, _, _: CoroutineScope, _: AgentRunConfig, _: PromptRunConfig, _, _, _ ->
          prompts += prompt
          "ok"
        },
        mcpSessionsOpener = testMcpSessionsOpener,
        mcpSessionsCloser = testMcpSessionsCloser,
      )
      .test("x y")

    prompts shouldBe listOf("Arg: x", "Arg: y")
  }

  test("outputFile matching a multiple option name writes output to the option's path per iteration") {
    val fs = FakeFileSystem()
    fs.createDirectories("/out".toPath())

    val cmd =
      CommandSpec(
        "cmd",
        null,
        "code-reviewer",
        "Process {{ src }}",
        options = listOf(CommandOptionSpec("src", null, OptionType.FileType, required = false, multiple = true)),
        outputFile = "src",
      )

    val result =
      FilePromptedCommand(
          command = cmd,
          fileSystem = fs,
          executor = { prompt, _, _: CoroutineScope, _: AgentRunConfig, _: PromptRunConfig, _, _, _ ->
            "result for $prompt"
          },
          mcpSessionsOpener = testMcpSessionsOpener,
          mcpSessionsCloser = testMcpSessionsCloser,
        )
        .test("--src /out/a.txt --src /out/b.txt")

    result.output shouldBe ""
    fs.read("/out/a.txt".toPath()) { readUtf8() } shouldBe "result for Process /out/a.txt"
    fs.read("/out/b.txt".toPath()) { readUtf8() } shouldBe "result for Process /out/b.txt"
  }

  test("outputFile as Mustache template renders path per iteration and writes output there") {
    val fs = FakeFileSystem()
    fs.createDirectories("/out".toPath())

    val cmd =
      CommandSpec(
        "cmd",
        null,
        "code-reviewer",
        "Process {{ name }}",
        options = listOf(CommandOptionSpec("name", null, OptionType.StringType, required = false, multiple = true)),
        outputFile = "/out/{{ name }}.txt",
      )

    val result =
      FilePromptedCommand(
          command = cmd,
          fileSystem = fs,
          executor = { prompt, _, _: CoroutineScope, _: AgentRunConfig, _: PromptRunConfig, _, _, _ ->
            "done: $prompt"
          },
          mcpSessionsOpener = testMcpSessionsOpener,
          mcpSessionsCloser = testMcpSessionsCloser,
        )
        .test("--name foo --name bar")

    result.output shouldBe ""
    fs.read("/out/foo.txt".toPath()) { readUtf8() } shouldBe "done: Process foo"
    fs.read("/out/bar.txt".toPath()) { readUtf8() } shouldBe "done: Process bar"
  }

  test("null outputFile still prints responses to stdout with blank-line separators") {
    var i = 0
    val cmd =
      CommandSpec(
        "cmd",
        null,
        "code-reviewer",
        "Tag: {{ tag }}",
        options = listOf(CommandOptionSpec("tag", null, OptionType.StringType, required = false, multiple = true)),
      )

    val result =
      FilePromptedCommand(
          command = cmd,
          executor = { _, _, _: CoroutineScope, _: AgentRunConfig, _: PromptRunConfig, _, _, _ -> "r${++i}" },
          mcpSessionsOpener = testMcpSessionsOpener,
          mcpSessionsCloser = testMcpSessionsCloser,
        )
        .test("--tag a --tag b")

    result.output shouldBe "r1\n\nr2\n"
  }

  test("outputFile overwrites existing file content") {
    val fs = FakeFileSystem()
    fs.createDirectories("/out".toPath())
    fs.write("/out/a.txt".toPath()) { writeUtf8("old content") }

    val cmd =
      CommandSpec(
        "cmd",
        null,
        "code-reviewer",
        "body",
        options = listOf(CommandOptionSpec("src", null, OptionType.FileType, required = false, multiple = true)),
        outputFile = "src",
      )

    FilePromptedCommand(
        command = cmd,
        fileSystem = fs,
        executor = { _, _, _: CoroutineScope, _: AgentRunConfig, _: PromptRunConfig, _, _, _ -> "new content" },
        mcpSessionsOpener = testMcpSessionsOpener,
        mcpSessionsCloser = testMcpSessionsCloser,
      )
      .test("--src /out/a.txt")

    fs.read("/out/a.txt".toPath()) { readUtf8() } shouldBe "new content"
  }

  test("--dry-run with outputFile prints Markdown to stdout instead of writing to file") {
    val fs = FakeFileSystem()
    fs.createDirectories("/out".toPath())

    val cmd =
      CommandSpec(
        "cmd",
        null,
        "code-reviewer",
        "Process {{ src }}",
        options = listOf(CommandOptionSpec("src", null, OptionType.FileType, required = false, multiple = true)),
        outputFile = "src",
      )

    val result =
      FilePromptedCommand(
          command = cmd,
          fileSystem = fs,
          executor = { _, _, _: CoroutineScope, _: AgentRunConfig, _: PromptRunConfig, _, _, _ -> "updated content" },
          mcpSessionsOpener = testMcpSessionsOpener,
          mcpSessionsCloser = testMcpSessionsCloser,
        )
        .test("--dry-run --src /out/a.kt")

    result.output shouldBe "# Output File: `/out/a.kt`\n\n```\nupdated content\n```\n\n"
    fs.exists("/out/a.kt".toPath()) shouldBe false
  }

  test("--dry-run with outputFile over multiple iterations separates each block with blank lines") {
    val fs = FakeFileSystem()
    fs.createDirectories("/out".toPath())

    val cmd =
      CommandSpec(
        "cmd",
        null,
        "code-reviewer",
        "Process {{ src }}",
        options = listOf(CommandOptionSpec("src", null, OptionType.FileType, required = false, multiple = true)),
        outputFile = "src",
      )

    var i = 0
    val result =
      FilePromptedCommand(
          command = cmd,
          fileSystem = fs,
          executor = { _, _, _: CoroutineScope, _: AgentRunConfig, _: PromptRunConfig, _, _, _ -> "resp${++i}" },
          mcpSessionsOpener = testMcpSessionsOpener,
          mcpSessionsCloser = testMcpSessionsCloser,
        )
        .test("--dry-run --src /out/a.kt --src /out/b.kt")

    result.output shouldBe
      "# Output File: `/out/a.kt`\n\n```\nresp1\n```\n\n# Output File: `/out/b.kt`\n\n```\nresp2\n```\n\n"
    fs.exists("/out/a.kt".toPath()) shouldBe false
    fs.exists("/out/b.kt".toPath()) shouldBe false
  }

  test("--dry-run without outputFile behaves identically to normal mode") {
    var i = 0
    val cmd =
      CommandSpec(
        "cmd",
        null,
        "code-reviewer",
        "Tag: {{ tag }}",
        options = listOf(CommandOptionSpec("tag", null, OptionType.StringType, required = false, multiple = true)),
      )

    val result =
      FilePromptedCommand(
          command = cmd,
          executor = { _, _, _: CoroutineScope, _: AgentRunConfig, _: PromptRunConfig, _, _, _ -> "r${++i}" },
          mcpSessionsOpener = testMcpSessionsOpener,
          mcpSessionsCloser = testMcpSessionsCloser,
        )
        .test("--dry-run --tag a --tag b")

    result.output shouldBe "r1\n\nr2\n"
  }

  test("command permissions and externalDirectories are forwarded to AgentRunConfig") {
    var capturedConfig: AgentRunConfig? = null
    val cmd =
      CommandSpec(
        "cmd",
        null,
        "code-reviewer",
        "prompt",
        permissions = mapOf("text-write" to listOf(ToolPermission("*", isAllowed = false))),
        externalDirectories = mapOf("/tmp/**" to false),
      )

    FilePromptedCommand(
        command = cmd,
        executor = { _, _, _: CoroutineScope, config: AgentRunConfig, _: PromptRunConfig, _, _, _ ->
          capturedConfig = config
          "result"
        },
        mcpSessionsOpener = testMcpSessionsOpener,
        mcpSessionsCloser = testMcpSessionsCloser,
      )
      .test("")

    capturedConfig?.commandPermissions shouldBe mapOf("text-write" to listOf(ToolPermission("*", isAllowed = false)))
    capturedConfig?.commandExternalDirectories shouldBe mapOf("/tmp/**" to false)
  }

  // ── temperature precedence ───────────────────────────────────────────────────

  test("--temperature overrides frontmatter temperature") {
    val captured = mutableListOf<Double?>()
    val spec = CommandSpec(name = "demo", description = null, agentId = "a", promptBody = "go", temperature = 0.5)

    FilePromptedCommand(
        command = spec,
        executor = { _, _, _: CoroutineScope, config: AgentRunConfig, _: PromptRunConfig, _, _, _ ->
          captured += config.temperature
          "ok"
        },
        mcpSessionsOpener = testMcpSessionsOpener,
        mcpSessionsCloser = testMcpSessionsCloser,
      )
      .test("--temperature 0.9")

    captured.single() shouldBe 0.9
  }

  test("frontmatter temperature is used when --temperature is absent") {
    val captured = mutableListOf<Double?>()
    val spec = CommandSpec(name = "demo", description = null, agentId = "a", promptBody = "go", temperature = 0.5)

    FilePromptedCommand(
        command = spec,
        executor = { _, _, _: CoroutineScope, config: AgentRunConfig, _: PromptRunConfig, _, _, _ ->
          captured += config.temperature
          "ok"
        },
        mcpSessionsOpener = testMcpSessionsOpener,
        mcpSessionsCloser = testMcpSessionsCloser,
      )
      .test("")

    captured.single() shouldBe 0.5
  }

  test("no temperature anywhere passes null to AgentRunConfig") {
    val captured = mutableListOf<Double?>()
    val spec = CommandSpec(name = "demo", description = null, agentId = "a", promptBody = "go")

    FilePromptedCommand(
        command = spec,
        executor = { _, _, _: CoroutineScope, config: AgentRunConfig, _: PromptRunConfig, _, _, _ ->
          captured += config.temperature
          "ok"
        },
        mcpSessionsOpener = testMcpSessionsOpener,
        mcpSessionsCloser = testMcpSessionsCloser,
      )
      .test("")

    captured.single() shouldBe null
  }

  // ── --parallel option ────────────────────────────────────────────────────────

  test("--parallel 0 is rejected at parse time") {
    val spec = CommandSpec(name = "demo", description = null, agentId = "a", promptBody = "go")

    val result =
      FilePromptedCommand(
          command = spec,
          executor = { _, _, _: CoroutineScope, _: AgentRunConfig, _: PromptRunConfig, _, _, _ -> "ok" },
          mcpSessionsOpener = testMcpSessionsOpener,
          mcpSessionsCloser = testMcpSessionsCloser,
        )
        .test("--parallel 0")

    result.statusCode shouldNotBe 0
    result.output shouldContain "parallel"
  }

  test("--parallel 33 is rejected at parse time") {
    val spec = CommandSpec(name = "demo", description = null, agentId = "a", promptBody = "go")

    val result =
      FilePromptedCommand(
          command = spec,
          executor = { _, _, _: CoroutineScope, _: AgentRunConfig, _: PromptRunConfig, _, _, _ -> "ok" },
          mcpSessionsOpener = testMcpSessionsOpener,
          mcpSessionsCloser = testMcpSessionsCloser,
        )
        .test("--parallel 33")

    result.statusCode shouldNotBe 0
    result.output shouldContain "parallel"
  }

  test("--parallel > 1 without outputFile fails at run start") {
    val spec =
      CommandSpec(
        name = "demo",
        description = null,
        agentId = "a",
        promptBody = "go",
        options = listOf(CommandOptionSpec("each", null, OptionType.StringType, required = false, multiple = true)),
      )

    val result =
      FilePromptedCommand(
          command = spec,
          executor = { _, _, _: CoroutineScope, _: AgentRunConfig, _: PromptRunConfig, _, _, _ -> "ok" },
          mcpSessionsOpener = testMcpSessionsOpener,
          mcpSessionsCloser = testMcpSessionsCloser,
        )
        .test("--parallel 4 --each a --each b")

    result.statusCode shouldNotBe 0
    result.output shouldContain "outputFile"
  }

  test("frontmatter parallel is used when --parallel is absent") {
    val fs = FakeFileSystem()
    fs.createDirectories("/out".toPath())
    val inFlight = AtomicInteger(0)
    val peak = AtomicInteger(0)
    val spec =
      CommandSpec(
        name = "demo",
        description = null,
        agentId = "a",
        promptBody = "proc {{ each }}",
        options = listOf(CommandOptionSpec("each", null, OptionType.FileType, required = false, multiple = true)),
        outputFile = "each",
        parallel = 2,
      )

    FilePromptedCommand(
        command = spec,
        fileSystem = fs,
        executor = { _, _, _: CoroutineScope, _: AgentRunConfig, _: PromptRunConfig, _, _, _ ->
          val current = inFlight.incrementAndGet()
          peak.updateAndGet { existing -> maxOf(existing, current) }
          delay(30)
          inFlight.decrementAndGet()
          "result"
        },
        mcpSessionsOpener = testMcpSessionsOpener,
        mcpSessionsCloser = testMcpSessionsCloser,
      )
      .test("--each /out/a.txt --each /out/b.txt --each /out/c.txt --each /out/d.txt")

    peak.get() shouldBeLessThanOrEqual 2
  }

  test("--parallel overrides frontmatter parallel") {
    val fs = FakeFileSystem()
    fs.createDirectories("/out".toPath())
    val inFlight = AtomicInteger(0)
    val peak = AtomicInteger(0)
    val spec =
      CommandSpec(
        name = "demo",
        description = null,
        agentId = "a",
        promptBody = "proc {{ each }}",
        options = listOf(CommandOptionSpec("each", null, OptionType.FileType, required = false, multiple = true)),
        outputFile = "each",
        parallel = 1,
      )

    FilePromptedCommand(
        command = spec,
        fileSystem = fs,
        executor = { _, _, _: CoroutineScope, _: AgentRunConfig, _: PromptRunConfig, _, _, _ ->
          val current = inFlight.incrementAndGet()
          peak.updateAndGet { existing -> maxOf(existing, current) }
          delay(30)
          inFlight.decrementAndGet()
          "result"
        },
        mcpSessionsOpener = testMcpSessionsOpener,
        mcpSessionsCloser = testMcpSessionsCloser,
      )
      .test(
        "--parallel 4 --each /out/a.txt --each /out/b.txt --each /out/c.txt --each /out/d.txt --each /out/e.txt --each /out/f.txt"
      )

    peak.get() shouldBeLessThanOrEqual 4
  }

  test("no parallel anywhere runs sequentially") {
    val inFlight = AtomicInteger(0)
    val peak = AtomicInteger(0)
    val spec =
      CommandSpec(
        name = "demo",
        description = null,
        agentId = "a",
        promptBody = "proc {{ tag }}",
        options = listOf(CommandOptionSpec("tag", null, OptionType.StringType, required = false, multiple = true)),
      )

    FilePromptedCommand(
        command = spec,
        executor = { _, _, _: CoroutineScope, _: AgentRunConfig, _: PromptRunConfig, _, _, _ ->
          val current = inFlight.incrementAndGet()
          peak.updateAndGet { existing -> maxOf(existing, current) }
          delay(10)
          inFlight.decrementAndGet()
          "result"
        },
        mcpSessionsOpener = testMcpSessionsOpener,
        mcpSessionsCloser = testMcpSessionsCloser,
      )
      .test("--tag a --tag b --tag c --tag d")

    peak.get() shouldBe 1
  }

  test("parallel iterations with outputFile each write their own file") {
    val fs = FakeFileSystem()
    fs.createDirectories("/out".toPath())
    val spec =
      CommandSpec(
        name = "demo",
        description = null,
        agentId = "a",
        promptBody = "proc {{ each }}",
        options = listOf(CommandOptionSpec("each", null, OptionType.FileType, required = false, multiple = true)),
        outputFile = "each",
        parallel = 3,
      )

    FilePromptedCommand(
        command = spec,
        fileSystem = fs,
        executor = { prompt, _, _: CoroutineScope, _: AgentRunConfig, _: PromptRunConfig, _, _, _ -> "done: $prompt" },
        mcpSessionsOpener = testMcpSessionsOpener,
        mcpSessionsCloser = testMcpSessionsCloser,
      )
      .test("--each /out/a.txt --each /out/b.txt --each /out/c.txt")

    fs.read("/out/a.txt".toPath()) { readUtf8() } shouldBe "done: proc /out/a.txt"
    fs.read("/out/b.txt".toPath()) { readUtf8() } shouldBe "done: proc /out/b.txt"
    fs.read("/out/c.txt".toPath()) { readUtf8() } shouldBe "done: proc /out/c.txt"
  }

  test("--dry-run with outputFile and null executor response renders empty string") {
    val fs = FakeFileSystem()
    fs.createDirectories("/out".toPath())

    val cmd =
      CommandSpec(
        "cmd",
        null,
        "code-reviewer",
        "Process {{ src }}",
        options = listOf(CommandOptionSpec("src", null, OptionType.FileType, required = false, multiple = true)),
        outputFile = "src",
      )

    val result =
      FilePromptedCommand(
          command = cmd,
          fileSystem = fs,
          executor = { _, _, _: CoroutineScope, _: AgentRunConfig, _: PromptRunConfig, _, _, _ -> null },
          mcpSessionsOpener = testMcpSessionsOpener,
          mcpSessionsCloser = testMcpSessionsCloser,
        )
        .test("--dry-run --src /out/a.kt")

    result.output shouldBe "# Output File: `/out/a.kt`\n\n```\n\n```\n\n"
    fs.exists("/out/a.kt".toPath()) shouldBe false
  }

  test("outputFile with null executor response writes empty string to disk") {
    val fs = FakeFileSystem()
    fs.createDirectories("/out".toPath())

    val cmd =
      CommandSpec(
        "cmd",
        null,
        "code-reviewer",
        "Process {{ src }}",
        options = listOf(CommandOptionSpec("src", null, OptionType.FileType, required = false, multiple = true)),
        outputFile = "src",
      )

    FilePromptedCommand(
        command = cmd,
        fileSystem = fs,
        executor = { _, _, _: CoroutineScope, _: AgentRunConfig, _: PromptRunConfig, _, _, _ -> null },
        mcpSessionsOpener = testMcpSessionsOpener,
        mcpSessionsCloser = testMcpSessionsCloser,
      )
      .test("--src /out/a.kt")

    fs.read("/out/a.kt".toPath()) { readUtf8() } shouldBe ""
  }

  test("executor metrics callback is invoked when provided") {
    val metrics = AgentRunMetrics(null, null, 1, 0, 100L)

    val result =
      FilePromptedCommand(
          command = sampleCommand,
          executor = { _, _, _: CoroutineScope, _: AgentRunConfig, _: PromptRunConfig, _, onMetrics, _ ->
            onMetrics?.invoke(metrics)
            "ok"
          },
          mcpSessionsOpener = testMcpSessionsOpener,
          mcpSessionsCloser = testMcpSessionsCloser,
        )
        .test("")

    result.statusCode shouldBe 0
  }

  test("benchmark summary is aggregated once at the end across iterations") {
    val metrics = AgentRunMetrics(null, null, 1, 0, 100L)
    val result =
      FilePromptedCommand(
          command = sampleCommand,
          interactive = true,
          executor = { _, _, _: CoroutineScope, _: AgentRunConfig, _: PromptRunConfig, _, onMetrics, _ ->
            onMetrics?.invoke(metrics)
            "ok"
          },
          mcpSessionsOpener = testMcpSessionsOpener,
          mcpSessionsCloser = testMcpSessionsCloser,
        )
        .test("--benchmark a b")

    (result.stderr.split("---").size - 1) shouldBe 1
    result.stderr shouldContain "2 LLM calls · 0 tool calls"
  }

  test("no benchmark summary without --benchmark even if interactive") {
    val metrics = AgentRunMetrics(null, null, 1, 0, 100L)
    val result =
      FilePromptedCommand(
          command = sampleCommand,
          interactive = true,
          executor = { _, _, _: CoroutineScope, _: AgentRunConfig, _: PromptRunConfig, _, onMetrics, _ ->
            onMetrics?.invoke(metrics)
            "ok"
          },
          mcpSessionsOpener = testMcpSessionsOpener,
          mcpSessionsCloser = testMcpSessionsCloser,
        )
        .test("")

    result.stderr shouldNotContain "---"
  }

  test("no benchmark summary when --benchmark is set but not interactive") {
    val metrics = AgentRunMetrics(null, null, 1, 0, 100L)
    val result =
      FilePromptedCommand(
          command = sampleCommand,
          interactive = false,
          executor = { _, _, _: CoroutineScope, _: AgentRunConfig, _: PromptRunConfig, _, onMetrics, _ ->
            onMetrics?.invoke(metrics)
            "ok"
          },
          mcpSessionsOpener = testMcpSessionsOpener,
          mcpSessionsCloser = testMcpSessionsCloser,
        )
        .test("--benchmark")

    result.stderr shouldNotContain "---"
  }

  test("onStatus is provided to the executor when interactive and sequential") {
    var receivedOnStatus: ((AgentStatus) -> Unit)? = null

    FilePromptedCommand(
        command = sampleCommand,
        interactive = true,
        executor = { _, _, _: CoroutineScope, _: AgentRunConfig, _: PromptRunConfig, _, _, onStatus ->
          receivedOnStatus = onStatus
          onStatus?.invoke(AgentStatus.CallingModel)
          "ok"
        },
        mcpSessionsOpener = testMcpSessionsOpener,
        mcpSessionsCloser = testMcpSessionsCloser,
      )
      .test("")

    (receivedOnStatus != null) shouldBe true
  }

  test("onStatus is null when running iterations in parallel") {
    val fs = FakeFileSystem()
    fs.createDirectories("/out".toPath())
    val seenNonNull = AtomicBoolean(false)
    val cmd =
      CommandSpec(
        "cmd",
        null,
        "code-reviewer",
        "Process {{ name }}",
        options = listOf(CommandOptionSpec("name", null, OptionType.StringType, required = false, multiple = true)),
        outputFile = "/out/{{ name }}.txt",
      )

    FilePromptedCommand(
        command = cmd,
        fileSystem = fs,
        interactive = true,
        executor = { _, _, _: CoroutineScope, _: AgentRunConfig, _: PromptRunConfig, _, _, onStatus ->
          if (onStatus != null) seenNonNull.set(true)
          "ok"
        },
        mcpSessionsOpener = testMcpSessionsOpener,
        mcpSessionsCloser = testMcpSessionsCloser,
      )
      .test("--parallel 2 --name foo --name bar")

    seenNonNull.get() shouldBe false
  }

  test("output file template is resolved from boolean and string scalar option bindings") {
    val cmd =
      CommandSpec(
        "cmd",
        null,
        "code-reviewer",
        "Process",
        options =
          listOf(
            CommandOptionSpec("format", null, OptionType.StringType, required = false, multiple = false),
            CommandOptionSpec("verbose", null, OptionType.BooleanFlagType, required = false, multiple = false),
          ),
        outputFile = "out-{{ format }}.txt",
      )

    val result =
      FilePromptedCommand(
          command = cmd,
          executor = { _, _, _: CoroutineScope, _: AgentRunConfig, _: PromptRunConfig, _, _, _ -> "ok" },
          mcpSessionsOpener = testMcpSessionsOpener,
          mcpSessionsCloser = testMcpSessionsCloser,
        )
        .test("--format json --verbose --dry-run")

    result.statusCode shouldBe 0
    result.output shouldContain "out-json.txt"
  }
}
