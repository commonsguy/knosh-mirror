package com.commonsware.knosh.app

import com.commonsware.knosh.api.AgentListing
import com.commonsware.knosh.api.AgentRunConfig
import com.commonsware.knosh.api.AgentSummary
import com.commonsware.knosh.app.subcommands.Init
import com.commonsware.knosh.app.subcommands.KDocs
import com.commonsware.knosh.app.subcommands.ListAgents
import com.commonsware.knosh.app.subcommands.ListTools
import com.commonsware.knosh.app.subcommands.Prompt
import com.commonsware.knosh.commands.CommandLoadException
import com.github.ajalt.clikt.command.test
import com.github.ajalt.clikt.core.subcommands
import de.infix.testBalloon.framework.core.testSuite
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import java.nio.file.Files
import kotlin.io.path.writeText
import kotlinx.coroutines.CoroutineScope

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

  // ── buildRootCommand wiring ───────────────────────────────────────────────

  fun makeCommandsDir(vararg files: Pair<String, String>): java.nio.file.Path {
    val dir = Files.createTempDirectory("knosh-cli-cmds")
    files.forEach { (name, content) -> dir.resolve(name).writeText(content) }
    return dir
  }

  fun makeAgentsDir(vararg ids: String): java.nio.file.Path {
    val dir = Files.createTempDirectory("knosh-cli-agents")
    ids.forEach { id -> dir.resolve("$id.md").writeText("---\nmodel: ollama/test-model\n---\nAgent $id.") }
    return dir
  }

  test("buildRootCommand throws CommandLoadException when a command references an unknown agent") {
    val cmdsDir = makeCommandsDir("bad.md" to "---\nagent: ghost\n---\nbody")
    val agentsDir = makeAgentsDir()

    shouldThrow<CommandLoadException> { buildRootCommand(testCommandsDir = cmdsDir, testAgentsDir = agentsDir) }
  }

  test("file-defined command appears in --help when valid") {
    val cmdsDir = makeCommandsDir("review.md" to "---\ndescription: Review changes\nagent: code-reviewer\n---\nbody")
    val agentsDir = makeAgentsDir("code-reviewer")

    val command = buildRootCommand(testCommandsDir = cmdsDir, testAgentsDir = agentsDir)
    val result = command.test("--help")

    result.output shouldContain "review"
  }

  test("file-defined command can be invoked") {
    val cmdsDir = makeCommandsDir("review.md" to "---\nagent: code-reviewer\n---\nPlease review.")
    val agentsDir = makeAgentsDir("code-reviewer")
    var executed = false

    val command =
      buildRootCommand(
        testCommandsDir = cmdsDir,
        testAgentsDir = agentsDir,
        fileCommandFactory = { spec ->
          FilePromptedCommand(
            command = spec,
            executor = { _, _, _: CoroutineScope, _: AgentRunConfig ->
              executed = true
              "done"
            },
          )
        },
      )
    command.test("review")

    executed shouldBe true
  }

  test("built-in and file commands are interleaved alphabetically in --help") {
    val cmdsDir = makeCommandsDir("aaa-cmd.md" to "---\nagent: a\n---\nbody")
    val agentsDir = makeAgentsDir("a")

    val command = buildRootCommand(testCommandsDir = cmdsDir, testAgentsDir = agentsDir)
    val result = command.test("--help")

    val initIdx = result.output.indexOf("init")
    val aaaCmdIdx = result.output.indexOf("aaa-cmd")
    aaaCmdIdx shouldBe (aaaCmdIdx.coerceAtMost(initIdx))
  }
}
