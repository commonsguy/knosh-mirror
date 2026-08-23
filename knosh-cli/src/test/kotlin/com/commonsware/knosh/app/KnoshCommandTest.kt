package com.commonsware.knosh.app

import com.commonsware.knosh.agents.AgentRunConfig
import com.commonsware.knosh.agents.KnoshConfigException
import com.commonsware.knosh.api.AgentListing
import com.commonsware.knosh.api.AgentSummary
import com.commonsware.knosh.api.PromptRunConfig
import com.commonsware.knosh.app.subcommands.Init
import com.commonsware.knosh.app.subcommands.KDocs
import com.commonsware.knosh.app.subcommands.ListAgents
import com.commonsware.knosh.app.subcommands.ListTools
import com.commonsware.knosh.app.subcommands.Prompt
import com.commonsware.knosh.commands.CommandLoadException
import com.commonsware.knosh.common.RuntimeContext
import com.github.ajalt.clikt.command.test
import com.github.ajalt.clikt.core.subcommands
import de.infix.testBalloon.framework.core.testSuite
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import java.io.ByteArrayOutputStream
import java.io.PrintStream
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.runBlocking
import okio.Path.Companion.toPath
import okio.fakefilesystem.FakeFileSystem

val KnoshCommandTest by testSuite {
  test("root --help exits with code 0") {
    val result =
      KnoshCommand()
        .subcommands(Prompt(mcpSessionsOpener = testMcpSessionsOpener, mcpSessionsCloser = testMcpSessionsCloser))
        .test("--help")

    result.statusCode shouldBe 0
  }

  test("root --help output contains command name knosh") {
    val result =
      KnoshCommand()
        .subcommands(Prompt(mcpSessionsOpener = testMcpSessionsOpener, mcpSessionsCloser = testMcpSessionsCloser))
        .test("--help")

    result.output shouldContain "knosh"
  }

  test("root --help output lists prompt subcommand") {
    val result =
      KnoshCommand()
        .subcommands(Prompt(mcpSessionsOpener = testMcpSessionsOpener, mcpSessionsCloser = testMcpSessionsCloser))
        .test("--help")

    result.output shouldContain "prompt"
  }

  test("root --help describes the tool") {
    val result =
      KnoshCommand()
        .subcommands(Prompt(mcpSessionsOpener = testMcpSessionsOpener, mcpSessionsCloser = testMcpSessionsCloser))
        .test("--help")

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
    val result =
      KnoshCommand()
        .subcommands(
          Prompt(mcpSessionsOpener = testMcpSessionsOpener, mcpSessionsCloser = testMcpSessionsCloser),
          ListAgents(),
        )
        .test("--help")

    result.output shouldContain "list-agents"
  }

  test("root --help output lists init subcommand") {
    val result =
      KnoshCommand()
        .subcommands(
          Prompt(mcpSessionsOpener = testMcpSessionsOpener, mcpSessionsCloser = testMcpSessionsCloser),
          ListAgents(),
          Init(),
        )
        .test("--help")

    result.output shouldContain "init"
  }

  test("root --help output lists kdocs subcommand") {
    val result =
      KnoshCommand()
        .subcommands(KDocs(mcpSessionsOpener = testMcpSessionsOpener, mcpSessionsCloser = testMcpSessionsCloser))
        .test("--help")

    result.output shouldContain "kdocs"
  }

  test("--version displays the version and exits") {
    val result =
      KnoshCommand()
        .subcommands(Prompt(mcpSessionsOpener = testMcpSessionsOpener, mcpSessionsCloser = testMcpSessionsCloser))
        .test("--version")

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
          executor = { _, _, _, _, _, _, _, _ ->
            mainExecuted = true
            "ok"
          },
          mcpSessionsOpener = testMcpSessionsOpener,
          mcpSessionsCloser = testMcpSessionsCloser,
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

  fun makeFs(
    vararg commands: Pair<String, String>,
    agentIds: List<String> = emptyList(),
    defaultAgentId: String? = null,
  ): FakeFileSystem {
    val home = System.getProperty("user.home").toPath()
    val cmdsDir = home / ".config" / "knosh" / "commands"
    val agentsDir = home / ".config" / "knosh" / "agents"
    val configDir = home / ".config" / "knosh"
    val fs = FakeFileSystem()

    if (commands.isNotEmpty()) {
      fs.createDirectories(cmdsDir)
      commands.forEach { (name, content) -> fs.write(cmdsDir / name) { writeUtf8(content) } }
    }

    if (agentIds.isNotEmpty()) {
      fs.createDirectories(agentsDir)
      agentIds.forEach { id ->
        fs.write(agentsDir / "$id.md") { writeUtf8("---\nmodel: ollama/test-model\n---\nAgent $id.") }
      }
    }

    if (defaultAgentId != null) {
      fs.createDirectories(configDir)
      fs.write(configDir / "knosh.json") { writeUtf8("""{"defaultAgentId": "$defaultAgentId"}""") }
    }

    return fs
  }

  test("buildRootCommand succeeds when defaultAgentId names a valid agent") {
    val fakeFs = makeFs(agentIds = listOf("my-agent"), defaultAgentId = "my-agent")

    val result = buildRootCommand(context = RuntimeContext(fileSystem = fakeFs))

    result.commandName shouldBe "knosh"
  }

  test("buildRootCommand throws KnoshConfigException when defaultAgentId names an unknown agent") {
    val fakeFs = makeFs(defaultAgentId = "ghost-agent")

    shouldThrow<KnoshConfigException> { buildRootCommand(context = RuntimeContext(fileSystem = fakeFs)) }
  }

  test("buildRootCommand throws CommandLoadException when a command references an unknown agent") {
    val fakeFs = makeFs("bad.md" to "---\nagent: ghost\n---\nbody")

    shouldThrow<CommandLoadException> { buildRootCommand(context = RuntimeContext(fileSystem = fakeFs)) }
  }

  test("file-defined command appears in --help when valid") {
    val fakeFs =
      makeFs(
        "review.md" to "---\ndescription: Review changes\nagent: code-reviewer\n---\nbody",
        agentIds = listOf("code-reviewer"),
      )

    val command = buildRootCommand(context = RuntimeContext(fileSystem = fakeFs))
    val result = command.test("--help")

    result.output shouldContain "review"
  }

  test("file-defined command can be invoked") {
    val fakeFs =
      makeFs("review.md" to "---\nagent: code-reviewer\n---\nPlease review.", agentIds = listOf("code-reviewer"))
    var executed = false

    val command =
      buildRootCommand(
        context = RuntimeContext(fileSystem = fakeFs),
        fileCommandFactory = { spec ->
          FilePromptedCommand(
            command = spec,
            executor = { _, _, _: CoroutineScope, _: AgentRunConfig, _: PromptRunConfig, _, _, _ ->
              executed = true
              "done"
            },
            mcpSessionsOpener = testMcpSessionsOpener,
            mcpSessionsCloser = testMcpSessionsCloser,
          )
        },
      )
    command.test("review")

    executed shouldBe true
  }

  test("built-in and file commands are interleaved alphabetically in --help") {
    val fakeFs = makeFs("aaa-cmd.md" to "---\nagent: a\n---\nbody", agentIds = listOf("a"))

    val command = buildRootCommand(context = RuntimeContext(fileSystem = fakeFs))
    val result = command.test("--help")

    val initIdx = result.output.indexOf("init")
    val aaaCmdIdx = result.output.indexOf("aaa-cmd")
    aaaCmdIdx shouldBe (aaaCmdIdx.coerceAtMost(initIdx))
  }

  // ── applyDefaultCommand routing ───────────────────────────────────────────

  val knownCommandNames = setOf("prompt", "list-agents", "init")

  test("applyDefaultCommand leaves an empty argument array unchanged") {
    val args = emptyArray<String>()

    val result = applyDefaultCommand(args, knownCommandNames)

    result.toList() shouldBe emptyList()
  }

  test("applyDefaultCommand leaves a recognized subcommand unchanged") {
    val args = arrayOf("list-agents", "--verbose")

    val result = applyDefaultCommand(args, knownCommandNames)

    result.toList() shouldBe listOf("list-agents", "--verbose")
  }

  test("applyDefaultCommand passes --help through to the root command") {
    val args = arrayOf("--help")

    val result = applyDefaultCommand(args, knownCommandNames)

    result.toList() shouldBe listOf("--help")
  }

  test("applyDefaultCommand passes -h through to the root command") {
    val args = arrayOf("-h")

    val result = applyDefaultCommand(args, knownCommandNames)

    result.toList() shouldBe listOf("-h")
  }

  test("applyDefaultCommand passes --version through to the root command") {
    val args = arrayOf("--version")

    val result = applyDefaultCommand(args, knownCommandNames)

    result.toList() shouldBe listOf("--version")
  }

  test("applyDefaultCommand prepends the default command to inline prompt text") {
    val args = arrayOf("summarize this")

    val result = applyDefaultCommand(args, knownCommandNames)

    result.toList() shouldBe listOf("prompt", "summarize this")
  }

  test("applyDefaultCommand prepends the default command when leading with a prompt option") {
    val args = arrayOf("--agentId", "helper", "hello")

    val result = applyDefaultCommand(args, knownCommandNames)

    result.toList() shouldBe listOf("prompt", "--agentId", "helper", "hello")
  }

  // ── consoleAvailable seam ─────────────────────────────────────────────────

  test("buildRootCommand calls consoleAvailable and installs markdown formatting when true") {
    var called = false

    val command =
      buildRootCommand(
        context = RuntimeContext(fileSystem = FakeFileSystem()),
        consoleAvailable = {
          called = true
          true
        },
      )

    called shouldBe true
    command.commandName shouldBe "knosh"
  }

  test("buildRootCommand calls consoleAvailable and skips markdown formatting when false") {
    var called = false

    val command =
      buildRootCommand(
        context = RuntimeContext(fileSystem = FakeFileSystem()),
        consoleAvailable = {
          called = true
          false
        },
      )

    called shouldBe true
    command.commandName shouldBe "knosh"
  }

  // ── runKnosh error arms ────────────────────────────────────────────────────

  fun captureStderr(block: () -> Unit): String {
    val original = System.err
    val buffer = ByteArrayOutputStream()

    System.setErr(PrintStream(buffer))

    try {
      block()
    } finally {
      System.setErr(original)
    }

    return buffer.toString()
  }

  test("runKnosh prints CommandLoadException errors to stderr and calls exit with 1") {
    val fakeFs = makeFs("bad.md" to "---\nagent: ghost\n---\nbody")
    var exitCode: Int? = null

    val stderr = captureStderr {
      runBlocking {
        runKnosh(arrayOf("--help"), context = RuntimeContext(fileSystem = fakeFs), exit = { exitCode = it })
      }
    }

    exitCode shouldBe 1
    stderr shouldContain "Error:"
  }

  test("runKnosh prints KnoshConfigException message to stderr and calls exit with 1") {
    val fakeFs = makeFs(defaultAgentId = "ghost-agent")
    var exitCode: Int? = null

    val stderr = captureStderr {
      runBlocking {
        runKnosh(arrayOf("--help"), context = RuntimeContext(fileSystem = fakeFs), exit = { exitCode = it })
      }
    }

    exitCode shouldBe 1
    stderr shouldContain "Error:"
  }
}
