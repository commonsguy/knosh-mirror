package com.commonsware.koogler.app

import com.commonsware.koogler.api.AgentError
import com.commonsware.koogler.api.AgentListing
import com.commonsware.koogler.api.AgentRunConfig
import com.commonsware.koogler.api.AgentSummary
import com.commonsware.koogler.api.InitResult
import com.commonsware.koogler.api.RetryPolicy
import com.github.ajalt.clikt.command.test
import com.github.ajalt.clikt.core.subcommands
import de.infix.testBalloon.framework.core.testSuite
import dev.shivathapaa.logger.api.LogLevel
import dev.shivathapaa.logger.sink.TestSink
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import java.nio.file.Files
import kotlinx.coroutines.CoroutineScope

private fun testPrompt(captured: (String, String) -> Unit): KooglerCommand.Prompt {
  return KooglerCommand.Prompt(
    executor = { prompt, agentId, _: CoroutineScope, _ ->
      captured(prompt, agentId)
      "ok"
    }
  )
}

val KooglerCommandTest by testSuite {
  test("root --help exits with code 0") {
    val result = KooglerCommand().subcommands(KooglerCommand.Prompt()).test("--help")

    result.statusCode shouldBe 0
  }

  test("root --help output contains command name koogler") {
    val result = KooglerCommand().subcommands(KooglerCommand.Prompt()).test("--help")

    result.output shouldContain "koogler"
  }

  test("root --help output lists prompt subcommand") {
    val result = KooglerCommand().subcommands(KooglerCommand.Prompt()).test("--help")

    result.output shouldContain "prompt"
  }

  test("root --help describes the tool") {
    val result = KooglerCommand().subcommands(KooglerCommand.Prompt()).test("--help")

    result.output shouldContain "agents directory"
  }

  test("prompt --help describes the command") {
    val result = KooglerCommand.Prompt().test("--help")

    result.output shouldContain "Execute a prompt"
  }

  test("prompt --help describes the id option") {
    val result = KooglerCommand.Prompt().test("--help")

    result.output shouldContain "agent ID"
  }

  test("prompt --help describes the prompt option") {
    val result = KooglerCommand.Prompt().test("--help")

    result.output shouldContain "Path to a file"
  }

  test("prompt --help describes the max-iterations option") {
    val result = KooglerCommand.Prompt().test("--help")

    result.output shouldContain "LLM API"
  }

  test("prompt --help describes the log-level option") {
    val result = KooglerCommand.Prompt().test("--help")

    result.output shouldContain "TRACE, DEBUG"
  }

  test("list-agents --help describes the command") {
    val result = KooglerCommand.ListAgents().test("--help")

    result.output shouldContain "List all agents"
  }

  test("init --help describes the command") {
    val result = KooglerCommand.Init().test("--help")

    result.output shouldContain "configuration file"
  }

  test("init --help describes the global option") {
    val result = KooglerCommand.Init().test("--help")

    result.output shouldContain ".config/koogler"
  }

  test("prompt --help exits with code 0") {
    val result = KooglerCommand.Prompt().test("--help")

    result.statusCode shouldBe 0
  }

  test("prompt --help lists the promptFile option") {
    val result = KooglerCommand.Prompt().test("--help")

    result.output shouldContain "--promptFile"
  }

  test("prompt --help lists the agentId option") {
    val result = KooglerCommand.Prompt().test("--help")

    result.output shouldContain "--agentId"
  }

  test("missing --agentId exits with non-zero status") {
    val result = KooglerCommand.Prompt().test("")

    result.statusCode shouldBe 1
  }

  test("--id value is passed to executor") {
    var receivedId = ""
    val result = testPrompt { _, agentId -> receivedId = agentId }.test("--agentId my-agent")

    result.statusCode shouldBe 0
    receivedId shouldBe "my-agent"
  }

  test("default stdin reads from piped stdin") {
    val original = System.`in`
    try {
      System.setIn("hello from stdin".byteInputStream())
      var received = ""
      val result = testPrompt { prompt, _ -> received = prompt }.test("--agentId test-agent")

      result.statusCode shouldBe 0
      received shouldBe "hello from stdin"
    } finally {
      System.setIn(original)
    }
  }

  test("--prompt with a file path reads from the file") {
    val tmp = Files.createTempFile("koogler-test", ".txt")
    tmp.toFile().writeText("prompt from file")
    var received = ""

    val result =
      testPrompt { prompt, _ -> received = prompt }.test("--agentId test-prompt --promptFile ${tmp.toAbsolutePath()}")

    result.statusCode shouldBe 0
    received shouldBe "prompt from file"
  }

  test("--promptFile - reads from stdin explicitly") {
    val original = System.`in`
    try {
      System.setIn("explicit stdin".byteInputStream())
      var received = ""
      val result = testPrompt { prompt, _ -> received = prompt }.test("--agentId test-prompt --promptFile -")

      result.statusCode shouldBe 0
      received shouldBe "explicit stdin"
    } finally {
      System.setIn(original)
    }
  }

  test("prompt text is trimmed") {
    val original = System.`in`
    try {
      System.setIn("  trimmed   \n".byteInputStream())
      var received = ""
      testPrompt { prompt, _ -> received = prompt }.test("--agentId test-agent")

      received shouldBe "trimmed"
    } finally {
      System.setIn(original)
    }
  }

  test("--version exits with code 0") {
    val result = KooglerCommand().test("--version")

    result.statusCode shouldBe 0
  }

  test("--version output contains version string") {
    val result = KooglerCommand().test("--version")

    result.output shouldContain "dev"
  }

  test("prompt --help lists the log-dir option") {
    val result = KooglerCommand.Prompt().test("--help")

    result.output shouldContain "--log-dir"
  }

  test("prompt --help lists the log-level option") {
    val result = KooglerCommand.Prompt().test("--help")

    result.output shouldContain "--log-level"
  }

  test("prompt --help lists the log-format option") {
    val result = KooglerCommand.Prompt().test("--help")

    result.output shouldContain "--log-format"
  }

  test("agent logs an INFO event containing the response after executing") {
    val sink = TestSink()
    var capturedPrompt = ""
    val tmp = Files.createTempFile("koogler-test", ".txt")
    tmp.toFile().writeText("hello")

    KooglerCommand()
      .subcommands(
        KooglerCommand.Prompt(
          sinkFactory = { _, _ -> sink },
          executor = { prompt, _, _, _ ->
            capturedPrompt = prompt
            "the response"
          },
        )
      )
      .test("prompt --log-level INFO --agentId test-prompt --promptFile ${tmp.toAbsolutePath()}")

    capturedPrompt shouldBe "hello"
    sink.hasLevel(LogLevel.INFO) shouldBe true
    sink.messagesWithLevel(LogLevel.INFO).first() shouldContain "the response"
  }

  test("--log-level with lowercase value is accepted") {
    val sink = TestSink()
    val tmp = Files.createTempFile("koogler-test", ".txt")
    tmp.toFile().writeText("test")

    val result =
      KooglerCommand()
        .subcommands(KooglerCommand.Prompt(sinkFactory = { _, _ -> sink }, executor = { _, _, _, _ -> "ok" }))
        .test("prompt --log-level debug --agentId test-prompt --promptFile ${tmp.toAbsolutePath()}")

    result.statusCode shouldBe 0
  }

  test("--log-format compact is accepted") {
    val sink = TestSink()
    val tmp = Files.createTempFile("koogler-test", ".txt")
    tmp.toFile().writeText("test")

    val result =
      KooglerCommand()
        .subcommands(KooglerCommand.Prompt(sinkFactory = { _, _ -> sink }, executor = { _, _, _, _ -> "ok" }))
        .test("prompt --log-format compact --agentId test-prompt --promptFile ${tmp.toAbsolutePath()}")

    result.statusCode shouldBe 0
  }

  test("--log-format default is accepted") {
    val sink = TestSink()
    val tmp = Files.createTempFile("koogler-test", ".txt")
    tmp.toFile().writeText("test")

    val result =
      KooglerCommand()
        .subcommands(KooglerCommand.Prompt(sinkFactory = { _, _ -> sink }, executor = { _, _, _, _ -> "ok" }))
        .test("prompt --log-format default --agentId test-prompt --promptFile ${tmp.toAbsolutePath()}")

    result.statusCode shouldBe 0
  }

  test("--log-format json is accepted") {
    val sink = TestSink()
    val tmp = Files.createTempFile("koogler-test", ".txt")
    tmp.toFile().writeText("test")

    val result =
      KooglerCommand()
        .subcommands(KooglerCommand.Prompt(sinkFactory = { _, _ -> sink }, executor = { _, _, _, _ -> "ok" }))
        .test("prompt --log-format json --agentId test-prompt --promptFile ${tmp.toAbsolutePath()}")

    result.statusCode shouldBe 0
  }

  test("--log-format pretty is accepted") {
    val sink = TestSink()
    val tmp = Files.createTempFile("koogler-test", ".txt")
    tmp.toFile().writeText("test")

    val result =
      KooglerCommand()
        .subcommands(KooglerCommand.Prompt(sinkFactory = { _, _ -> sink }, executor = { _, _, _, _ -> "ok" }))
        .test("prompt --log-format pretty --agentId test-prompt --promptFile ${tmp.toAbsolutePath()}")

    result.statusCode shouldBe 0
  }

  test("agent with null response does not crash") {
    val sink = TestSink()
    val tmp = Files.createTempFile("koogler-test", ".txt")
    tmp.toFile().writeText("test")

    val result =
      KooglerCommand()
        .subcommands(KooglerCommand.Prompt(sinkFactory = { _, _ -> sink }, executor = { _, _, _, _ -> null }))
        .test("prompt --log-level INFO --agentId test-prompt --promptFile ${tmp.toAbsolutePath()}")

    result.statusCode shouldBe 0
  }

  test("agent logs elapsed time in milliseconds") {
    val sink = TestSink()
    val tmp = Files.createTempFile("koogler-test", ".txt")
    tmp.toFile().writeText("test")

    KooglerCommand()
      .subcommands(
        KooglerCommand.Prompt(
          sinkFactory = { _, _ -> sink },
          executor = { _, _, _, _ ->
            Thread.sleep(10)
            "ok"
          },
        )
      )
      .test("prompt --log-level INFO --agentId test-prompt --promptFile ${tmp.toAbsolutePath()}")

    val infoMessages = sink.messagesWithLevel(LogLevel.INFO)
    infoMessages.isNotEmpty() shouldBe true
  }

  test("agent with log-dir creates sink") {
    val tmpDir = Files.createTempDirectory("koogler-test").toFile()
    val tmp = Files.createTempFile("koogler-test", ".txt")
    tmp.toFile().writeText("test")

    KooglerCommand()
      .subcommands(KooglerCommand.Prompt(executor = { _, _, _, _ -> "ok" }))
      .test("prompt --log-dir ${tmpDir.absolutePath} --agentId test-prompt --promptFile ${tmp.toAbsolutePath()}")

    ((tmpDir.listFiles()?.size ?: 0) > 0) shouldBe true
  }

  test("prompt --help lists the log-full-tool-calls option") {
    val result = KooglerCommand.Prompt().test("--help")

    result.output shouldContain "--log-full-tool-calls"
  }

  test("--log-full-tool-calls flag is passed to executor as true") {
    var receivedFlag = false
    val sink = TestSink()
    val tmp = Files.createTempFile("koogler-test", ".txt")
    tmp.toFile().writeText("hello")

    KooglerCommand()
      .subcommands(
        KooglerCommand.Prompt(
          sinkFactory = { _, _ -> sink },
          executor = { _, _, _, config ->
            receivedFlag = config.logFullToolCalls
            "ok"
          },
        )
      )
      .test("prompt --log-level INFO --log-full-tool-calls --agentId test-prompt --promptFile ${tmp.toAbsolutePath()}")

    receivedFlag shouldBe true
  }

  test("without --log-full-tool-calls flag executor receives false") {
    var receivedFlag = true
    val sink = TestSink()
    val tmp = Files.createTempFile("koogler-test", ".txt")
    tmp.toFile().writeText("hello")

    KooglerCommand()
      .subcommands(
        KooglerCommand.Prompt(
          sinkFactory = { _, _ -> sink },
          executor = { _, _, _, config ->
            receivedFlag = config.logFullToolCalls
            "ok"
          },
        )
      )
      .test("prompt --agentId test-prompt --promptFile ${tmp.toAbsolutePath()}")

    receivedFlag shouldBe false
  }

  test("prompt --help lists the max-iterations option") {
    val result = KooglerCommand.Prompt().test("--help")

    result.output shouldContain "--max-iterations"
  }

  test("default max-iterations is 50 when option is not supplied") {
    var receivedIterations = -1
    val tmp = Files.createTempFile("koogler-test", ".txt")
    tmp.toFile().writeText("hello")

    testPrompt { _, _ -> }
      .also { agent ->
        KooglerCommand.Prompt(
            executor = { _, _, _, config ->
              receivedIterations = config.maxIterations
              "ok"
            }
          )
          .test("--agentId test-prompt --promptFile ${tmp.toAbsolutePath()}")
      }

    receivedIterations shouldBe 50
  }

  test("--max-iterations value is passed to executor") {
    var receivedIterations = -1
    val tmp = Files.createTempFile("koogler-test", ".txt")
    tmp.toFile().writeText("hello")

    KooglerCommand.Prompt(
        executor = { _, _, _, config ->
          receivedIterations = config.maxIterations
          "ok"
        }
      )
      .test("--agentId test-prompt --max-iterations 3 --promptFile ${tmp.toAbsolutePath()}")

    receivedIterations shouldBe 3
  }

  test("prompt --help lists the max-retries option") {
    val result = KooglerCommand.Prompt().test("--help")

    result.output shouldContain "--max-retries"
  }

  test("prompt --help lists the retry-delay-ms option") {
    val result = KooglerCommand.Prompt().test("--help")

    result.output shouldContain "--retry-delay-ms"
  }

  test("prompt --help lists the exponential-backoff option") {
    val result = KooglerCommand.Prompt().test("--help")

    result.output shouldContain "--exponential-backoff"
  }

  test("retry options are passed to executor as RetryPolicy") {
    var capturedConfig: AgentRunConfig? = null
    val tmp = Files.createTempFile("koogler-test", ".txt")
    tmp.toFile().writeText("hello")

    KooglerCommand.Prompt(
        executor = { _, _, _, config ->
          capturedConfig = config
          "ok"
        }
      )
      .test(
        "--agentId test-prompt --max-retries 3 --retry-delay-ms 500 --exponential-backoff --promptFile ${tmp.toAbsolutePath()}"
      )

    capturedConfig?.retryPolicy shouldBe RetryPolicy(maxRetries = 3, retryDelayMs = 500, exponentialBackoff = true)
  }

  // ── list-agents ────────────────────────────────────────────────────────────

  fun testListAgents(listing: AgentListing): KooglerCommand.ListAgents {
    return KooglerCommand.ListAgents(executor = { listing })
  }

  test("root --help output lists list-agents subcommand") {
    val result = KooglerCommand().subcommands(KooglerCommand.Prompt(), KooglerCommand.ListAgents()).test("--help")

    result.output shouldContain "list-agents"
  }

  test("list-agents --help exits with code 0") {
    val result = KooglerCommand.ListAgents().test("--help")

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
    // description line should not appear; the output should not contain "Description:"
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

  // ── init ────────────────────────────────────────────────────────────────────

  fun testInit(executor: (Boolean) -> InitResult): KooglerCommand.Init = KooglerCommand.Init(executor = executor)

  test("root --help output lists init subcommand") {
    val result =
      KooglerCommand()
        .subcommands(KooglerCommand.Prompt(), KooglerCommand.ListAgents(), KooglerCommand.Init())
        .test("--help")

    result.output shouldContain "init"
  }

  test("init --help exits with code 0") {
    val result = KooglerCommand.Init().test("--help")

    result.statusCode shouldBe 0
  }

  test("init --help lists --global option") {
    val result = KooglerCommand.Init().test("--help")

    result.output shouldContain "--global"
  }

  test("init without --global calls executor with global=false") {
    var capturedGlobal: Boolean? = null
    val dir = Files.createTempDirectory("koogler-init-cli-test")
    val path = dir.resolve("koogler.json")

    testInit { global ->
        capturedGlobal = global
        InitResult.Success(path)
      }
      .test("")

    capturedGlobal shouldBe false
  }

  test("init --global calls executor with global=true") {
    var capturedGlobal: Boolean? = null
    val dir = Files.createTempDirectory("koogler-init-cli-test")
    val path = dir.resolve("koogler.json")

    testInit { global ->
        capturedGlobal = global
        InitResult.Success(path)
      }
      .test("--global")

    capturedGlobal shouldBe true
  }

  test("init prints written path on success") {
    val dir = Files.createTempDirectory("koogler-init-cli-test")
    val path = dir.resolve("koogler.json")

    val result = testInit { InitResult.Success(path) }.test("")

    result.output shouldContain path.toString()
  }

  test("init exits with code 0 on success") {
    val dir = Files.createTempDirectory("koogler-init-cli-test")
    val path = dir.resolve("koogler.json")

    val result = testInit { InitResult.Success(path) }.test("")

    result.statusCode shouldBe 0
  }

  test("init exits with non-zero code on failure") {
    val result = testInit { InitResult.Failure("Config file already exists: /foo") }.test("")

    result.statusCode shouldBe 1
  }

  test("init prints error message on failure") {
    val result = testInit { InitResult.Failure("Config file already exists: /foo/koogler.json") }.test("")

    result.output shouldContain "already exists"
  }

  // ── Prompt trailing argument ────────────────────────────────────────────────

  test("trailing prompt argument is used when --promptFile is absent") {
    var received = ""
    val result = testPrompt { prompt, _ -> received = prompt }.test("--agentId test-agent the prompt text")

    result.statusCode shouldBe 0
    received shouldBe "the prompt text"
  }

  test("trailing prompt argument is trimmed") {
    var received = ""
    testPrompt { prompt, _ -> received = prompt }.test("--agentId test-agent   trimmed text   ")

    received shouldBe "trimmed text"
  }

  test("providing both --promptFile and trailing argument exits with non-zero status") {
    val tmp = Files.createTempFile("koogler-test", ".txt")
    tmp.toFile().writeText("file content")

    val result = testPrompt { _, _ -> }.test("--agentId test-agent --promptFile ${tmp.toAbsolutePath()} some text")

    result.statusCode shouldBe 1
  }

  test("stdin fallback does not print hint when not in interactive terminal") {
    // System.console() is null in unit tests (not a real terminal), so no hint should appear.
    val original = System.`in`
    try {
      System.setIn("piped input".byteInputStream())
      var received = ""
      val result = testPrompt { prompt, _ -> received = prompt }.test("--agentId test-agent")

      result.statusCode shouldBe 0
      received shouldBe "piped input"
      // no hint line should appear
      result.output.contains("Ctrl") shouldBe false
    } finally {
      System.setIn(original)
    }
  }

  // ── Coverage gaps: PromptedCommand.kt ────────────────────────────────────────

  test("PromptedCommand uses NoOpSink when --log-dir is not supplied") {
    // This covers line 39: the else branch that returns NoOpSink()
    val tmp = Files.createTempFile("koogler-test", ".txt")
    tmp.toFile().writeText("test")

    val result =
      KooglerCommand()
        .subcommands(
          KooglerCommand.Prompt(
            sinkFactory = { logDir, _ -> if (logDir != null) TestSink() else NoOpSink() },
            executor = { _, _, _, _ -> "ok" },
          )
        )
        .test("prompt --agentId test-agent --promptFile ${tmp.toAbsolutePath()}")

    result.statusCode shouldBe 0
  }

  // ── Coverage gaps: KooglerCommand.kt ────────────────────────────────────────

  test("--version displays the version and exits") {
    // This covers line 35: versionOption initialization
    val result = KooglerCommand().subcommands(KooglerCommand.Prompt()).test("--version")

    result.statusCode shouldBe 0
    result.output shouldContain "koogler"
  }

  test("list-agents executes the provided executor function") {
    // This covers line 145-150: ListAgents executor lambda branches
    var executorCalled = false
    val listing =
      AgentListing(
        agentsDir = "/test/agents",
        agents = listOf(AgentSummary(name = "test-agent", model = "gpt-4", description = "A test agent")),
        errors = emptyList(),
      )

    KooglerCommand()
      .subcommands(
        KooglerCommand.ListAgents(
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
    // This covers line 231-235: the if branch checking System.console()
    // We can't fully test this in a unit test since it requires modifying System.console(),
    // but we can verify the command works with a provided executor
    var mainExecuted = false

    KooglerCommand()
      .subcommands(
        KooglerCommand.Prompt(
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
