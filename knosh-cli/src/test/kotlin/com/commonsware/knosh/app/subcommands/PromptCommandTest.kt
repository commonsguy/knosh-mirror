package com.commonsware.knosh.app.subcommands

import com.commonsware.knosh.agents.AgentRunMetrics
import com.commonsware.knosh.agents.AgentStatus
import com.commonsware.knosh.api.PromptRunConfig
import com.commonsware.knosh.api.RetryPolicy
import com.commonsware.knosh.app.KnoshCommand
import com.commonsware.knosh.app.NoOpSink
import com.commonsware.knosh.app.testMcpSessionsCloser
import com.commonsware.knosh.app.testMcpSessionsOpener
import com.github.ajalt.clikt.command.test
import com.github.ajalt.clikt.core.subcommands
import de.infix.testBalloon.framework.core.testSuite
import dev.shivathapaa.logger.sink.TestSink
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import kotlin.io.path.createTempDirectory
import kotlin.io.path.createTempFile
import kotlin.io.path.writeText
import kotlinx.coroutines.CoroutineScope
import okio.FileSystem
import okio.Path.Companion.toPath

internal fun testPrompt(captured: (String, String) -> Unit): Prompt {
  return Prompt(
    executor = { prompt, agentId, _: CoroutineScope, _, _, _, _, _ ->
      captured(prompt, agentId)
      "ok"
    },
    mcpSessionsOpener = testMcpSessionsOpener,
    mcpSessionsCloser = testMcpSessionsCloser,
  )
}

val PromptCommandTest by testSuite {
  test("prompt --help exits with code 0") {
    val result =
      Prompt(mcpSessionsOpener = testMcpSessionsOpener, mcpSessionsCloser = testMcpSessionsCloser).test("--help")

    result.statusCode shouldBe 0
  }

  test("prompt --help describes the command") {
    val result =
      Prompt(mcpSessionsOpener = testMcpSessionsOpener, mcpSessionsCloser = testMcpSessionsCloser).test("--help")

    result.output shouldContain "Execute a prompt"
  }

  test("prompt --help describes the id option") {
    val result =
      Prompt(mcpSessionsOpener = testMcpSessionsOpener, mcpSessionsCloser = testMcpSessionsCloser).test("--help")

    result.output shouldContain "agent ID"
  }

  test("prompt --help describes the prompt option") {
    val result =
      Prompt(mcpSessionsOpener = testMcpSessionsOpener, mcpSessionsCloser = testMcpSessionsCloser).test("--help")

    result.output shouldContain "Path to a file"
  }

  test("prompt --help describes the max-iterations option") {
    val result =
      Prompt(mcpSessionsOpener = testMcpSessionsOpener, mcpSessionsCloser = testMcpSessionsCloser).test("--help")

    result.output shouldContain "LLM API"
  }

  test("prompt --help describes the log-level option") {
    val result =
      Prompt(mcpSessionsOpener = testMcpSessionsOpener, mcpSessionsCloser = testMcpSessionsCloser).test("--help")

    result.output shouldContain "TRACE, DEBUG"
  }

  test("prompt --help exits with code 0") {
    val result =
      Prompt(mcpSessionsOpener = testMcpSessionsOpener, mcpSessionsCloser = testMcpSessionsCloser).test("--help")

    result.statusCode shouldBe 0
  }

  test("prompt --help lists the promptFile option") {
    val result =
      Prompt(mcpSessionsOpener = testMcpSessionsOpener, mcpSessionsCloser = testMcpSessionsCloser).test("--help")

    result.output shouldContain "--promptFile"
  }

  test("prompt --help lists the agentId option") {
    val result =
      Prompt(mcpSessionsOpener = testMcpSessionsOpener, mcpSessionsCloser = testMcpSessionsCloser).test("--help")

    result.output shouldContain "--agentId"
  }

  test("missing --agentId exits with non-zero status") {
    val result = Prompt(mcpSessionsOpener = testMcpSessionsOpener, mcpSessionsCloser = testMcpSessionsCloser).test("")

    result.statusCode shouldBe 1
  }

  test("defaultAgentId is used when --agentId is not supplied") {
    var receivedId = ""
    val result =
      Prompt(
          defaultAgentId = "fallback-agent",
          executor = { _, agentId, _: CoroutineScope, _, _, _, _, _ ->
            receivedId = agentId
            "ok"
          },
          mcpSessionsOpener = testMcpSessionsOpener,
          mcpSessionsCloser = testMcpSessionsCloser,
        )
        .test("the prompt")

    result.statusCode shouldBe 0
    receivedId shouldBe "fallback-agent"
  }

  test("--agentId overrides defaultAgentId") {
    var receivedId = ""
    val result =
      Prompt(
          defaultAgentId = "fallback-agent",
          executor = { _, agentId, _: CoroutineScope, _, _, _, _, _ ->
            receivedId = agentId
            "ok"
          },
          mcpSessionsOpener = testMcpSessionsOpener,
          mcpSessionsCloser = testMcpSessionsCloser,
        )
        .test("--agentId explicit-agent the prompt")

    result.statusCode shouldBe 0
    receivedId shouldBe "explicit-agent"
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
    val tmp = createTempFile("knosh-test", ".txt")
    tmp.writeText("prompt from file")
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

  test("prompt --help lists the log-dir option") {
    val result =
      Prompt(mcpSessionsOpener = testMcpSessionsOpener, mcpSessionsCloser = testMcpSessionsCloser).test("--help")

    result.output shouldContain "--log-dir"
  }

  test("prompt --help lists the log-level option") {
    val result =
      Prompt(mcpSessionsOpener = testMcpSessionsOpener, mcpSessionsCloser = testMcpSessionsCloser).test("--help")

    result.output shouldContain "--log-level"
  }

  test("prompt --help lists the log-format option") {
    val result =
      Prompt(mcpSessionsOpener = testMcpSessionsOpener, mcpSessionsCloser = testMcpSessionsCloser).test("--help")

    result.output shouldContain "--log-format"
  }

  test("--log-level with lowercase value is accepted") {
    val sink = TestSink()
    val tmp = createTempFile("knosh-test", ".txt")
    tmp.writeText("test")

    val result =
      KnoshCommand()
        .subcommands(
          Prompt(
            sinkFactory = { _, _ -> sink },
            executor = { _, _, _, _, _, _, _, _ -> "ok" },
            mcpSessionsOpener = testMcpSessionsOpener,
            mcpSessionsCloser = testMcpSessionsCloser,
          )
        )
        .test("prompt --log-level debug --agentId test-prompt --promptFile ${tmp.toAbsolutePath()}")

    result.statusCode shouldBe 0
  }

  test("--log-format compact is accepted") {
    val sink = TestSink()
    val tmp = createTempFile("knosh-test", ".txt")
    tmp.writeText("test")

    val result =
      KnoshCommand()
        .subcommands(
          Prompt(
            sinkFactory = { _, _ -> sink },
            executor = { _, _, _, _, _, _, _, _ -> "ok" },
            mcpSessionsOpener = testMcpSessionsOpener,
            mcpSessionsCloser = testMcpSessionsCloser,
          )
        )
        .test("prompt --log-format compact --agentId test-prompt --promptFile ${tmp.toAbsolutePath()}")

    result.statusCode shouldBe 0
  }

  test("--log-format default is accepted") {
    val sink = TestSink()
    val tmp = createTempFile("knosh-test", ".txt")
    tmp.writeText("test")

    val result =
      KnoshCommand()
        .subcommands(
          Prompt(
            sinkFactory = { _, _ -> sink },
            executor = { _, _, _, _, _, _, _, _ -> "ok" },
            mcpSessionsOpener = testMcpSessionsOpener,
            mcpSessionsCloser = testMcpSessionsCloser,
          )
        )
        .test("prompt --log-format default --agentId test-prompt --promptFile ${tmp.toAbsolutePath()}")

    result.statusCode shouldBe 0
  }

  test("--log-format json is accepted") {
    val sink = TestSink()
    val tmp = createTempFile("knosh-test", ".txt")
    tmp.writeText("test")

    val result =
      KnoshCommand()
        .subcommands(
          Prompt(
            sinkFactory = { _, _ -> sink },
            executor = { _, _, _, _, _, _, _, _ -> "ok" },
            mcpSessionsOpener = testMcpSessionsOpener,
            mcpSessionsCloser = testMcpSessionsCloser,
          )
        )
        .test("prompt --log-format json --agentId test-prompt --promptFile ${tmp.toAbsolutePath()}")

    result.statusCode shouldBe 0
  }

  test("--log-format pretty is accepted") {
    val sink = TestSink()
    val tmp = createTempFile("knosh-test", ".txt")
    tmp.writeText("test")

    val result =
      KnoshCommand()
        .subcommands(
          Prompt(
            sinkFactory = { _, _ -> sink },
            executor = { _, _, _, _, _, _, _, _ -> "ok" },
            mcpSessionsOpener = testMcpSessionsOpener,
            mcpSessionsCloser = testMcpSessionsCloser,
          )
        )
        .test("prompt --log-format pretty --agentId test-prompt --promptFile ${tmp.toAbsolutePath()}")

    result.statusCode shouldBe 0
  }

  test("--log-level with invalid value exits with non-zero status") {
    val result =
      Prompt(mcpSessionsOpener = testMcpSessionsOpener, mcpSessionsCloser = testMcpSessionsCloser)
        .test("--agentId test-agent --log-level INVALID")

    result.statusCode shouldBe 1
    result.output shouldContain "Invalid log level"
  }

  test("--log-format with invalid value exits with non-zero status") {
    val result =
      Prompt(mcpSessionsOpener = testMcpSessionsOpener, mcpSessionsCloser = testMcpSessionsCloser)
        .test("--agentId test-agent --log-format bad-format")

    result.statusCode shouldBe 1
    result.output shouldContain "Invalid log format"
  }

  test("agent with null response does not crash") {
    val sink = TestSink()
    val tmp = createTempFile("knosh-test", ".txt")
    tmp.writeText("test")

    val result =
      KnoshCommand()
        .subcommands(
          Prompt(
            sinkFactory = { _, _ -> sink },
            executor = { _, _, _, _, _, _, _, _ -> null },
            mcpSessionsOpener = testMcpSessionsOpener,
            mcpSessionsCloser = testMcpSessionsCloser,
          )
        )
        .test("prompt --log-level INFO --agentId test-prompt --promptFile ${tmp.toAbsolutePath()}")

    result.statusCode shouldBe 0
  }

  test("agent with log-dir creates sink") {
    val tmpDir = createTempDirectory("knosh-test")
    val tmp = createTempFile("knosh-test", ".txt")
    tmp.writeText("test")

    KnoshCommand()
      .subcommands(
        Prompt(
          executor = { _, _, _, _, _, _, _, _ -> "ok" },
          mcpSessionsOpener = testMcpSessionsOpener,
          mcpSessionsCloser = testMcpSessionsCloser,
        )
      )
      .test("prompt --log-dir ${tmpDir.toAbsolutePath()} --agentId test-prompt --promptFile ${tmp.toAbsolutePath()}")

    FileSystem.SYSTEM.list(tmpDir.toString().toPath()).isNotEmpty() shouldBe true
  }

  test("prompt --help lists the log-full-prompts option") {
    val result =
      Prompt(mcpSessionsOpener = testMcpSessionsOpener, mcpSessionsCloser = testMcpSessionsCloser).test("--help")

    result.output shouldContain "--log-full-prompts"
  }

  test("--log-full-prompts flag is passed to executor as true") {
    var receivedFlag = false
    val sink = TestSink()
    val tmp = createTempFile("knosh-test", ".txt")
    tmp.writeText("hello")

    KnoshCommand()
      .subcommands(
        Prompt(
          sinkFactory = { _, _ -> sink },
          executor = { _, _, _, _, config, _, _, _ ->
            receivedFlag = config.logFullPrompts
            "ok"
          },
          mcpSessionsOpener = testMcpSessionsOpener,
          mcpSessionsCloser = testMcpSessionsCloser,
        )
      )
      .test("prompt --log-full-prompts --agentId test-prompt --promptFile ${tmp.toAbsolutePath()}")

    receivedFlag shouldBe true
  }

  test("without --log-full-prompts flag executor receives false") {
    var receivedFlag = true
    val sink = TestSink()
    val tmp = createTempFile("knosh-test", ".txt")
    tmp.writeText("hello")

    KnoshCommand()
      .subcommands(
        Prompt(
          sinkFactory = { _, _ -> sink },
          executor = { _, _, _, _, config, _, _, _ ->
            receivedFlag = config.logFullPrompts
            "ok"
          },
          mcpSessionsOpener = testMcpSessionsOpener,
          mcpSessionsCloser = testMcpSessionsCloser,
        )
      )
      .test("prompt --agentId test-prompt --promptFile ${tmp.toAbsolutePath()}")

    receivedFlag shouldBe false
  }

  test("prompt --help lists the log-full-tool-calls option") {
    val result =
      Prompt(mcpSessionsOpener = testMcpSessionsOpener, mcpSessionsCloser = testMcpSessionsCloser).test("--help")

    result.output shouldContain "--log-full-tool-calls"
  }

  test("--log-full-tool-calls flag is passed to executor as true") {
    var receivedFlag = false
    val sink = TestSink()
    val tmp = createTempFile("knosh-test", ".txt")
    tmp.writeText("hello")

    KnoshCommand()
      .subcommands(
        Prompt(
          sinkFactory = { _, _ -> sink },
          executor = { _, _, _, config, _, _, _, _ ->
            receivedFlag = config.logFullToolCalls
            "ok"
          },
          mcpSessionsOpener = testMcpSessionsOpener,
          mcpSessionsCloser = testMcpSessionsCloser,
        )
      )
      .test("prompt --log-level INFO --log-full-tool-calls --agentId test-prompt --promptFile ${tmp.toAbsolutePath()}")

    receivedFlag shouldBe true
  }

  test("without --log-full-tool-calls flag executor receives false") {
    var receivedFlag = true
    val sink = TestSink()
    val tmp = createTempFile("knosh-test", ".txt")
    tmp.writeText("hello")

    KnoshCommand()
      .subcommands(
        Prompt(
          sinkFactory = { _, _ -> sink },
          executor = { _, _, _, config, _, _, _, _ ->
            receivedFlag = config.logFullToolCalls
            "ok"
          },
          mcpSessionsOpener = testMcpSessionsOpener,
          mcpSessionsCloser = testMcpSessionsCloser,
        )
      )
      .test("prompt --agentId test-prompt --promptFile ${tmp.toAbsolutePath()}")

    receivedFlag shouldBe false
  }

  test("prompt --help lists the max-iterations option") {
    val result =
      Prompt(mcpSessionsOpener = testMcpSessionsOpener, mcpSessionsCloser = testMcpSessionsCloser).test("--help")

    result.output shouldContain "--max-iterations"
  }

  test("default max-iterations is 50 when option is not supplied") {
    var receivedIterations = -1
    val tmp = createTempFile("knosh-test", ".txt")
    tmp.writeText("hello")

    testPrompt { _, _ -> }
      .also { agent ->
        Prompt(
            executor = { _, _, _, config, _, _, _, _ ->
              receivedIterations = config.maxIterations
              "ok"
            },
            mcpSessionsOpener = testMcpSessionsOpener,
            mcpSessionsCloser = testMcpSessionsCloser,
          )
          .test("--agentId test-prompt --promptFile ${tmp.toAbsolutePath()}")
      }

    receivedIterations shouldBe 50
  }

  test("--max-iterations value is passed to executor") {
    var receivedIterations = -1
    val tmp = createTempFile("knosh-test", ".txt")
    tmp.writeText("hello")

    Prompt(
        executor = { _, _, _, config, _, _, _, _ ->
          receivedIterations = config.maxIterations
          "ok"
        },
        mcpSessionsOpener = testMcpSessionsOpener,
        mcpSessionsCloser = testMcpSessionsCloser,
      )
      .test("--agentId test-prompt --max-iterations 3 --promptFile ${tmp.toAbsolutePath()}")

    receivedIterations shouldBe 3
  }

  test("prompt --help lists the max-retries option") {
    val result =
      Prompt(mcpSessionsOpener = testMcpSessionsOpener, mcpSessionsCloser = testMcpSessionsCloser).test("--help")

    result.output shouldContain "--max-retries"
  }

  test("prompt --help lists the retry-delay-ms option") {
    val result =
      Prompt(mcpSessionsOpener = testMcpSessionsOpener, mcpSessionsCloser = testMcpSessionsCloser).test("--help")

    result.output shouldContain "--retry-delay-ms"
  }

  test("prompt --help lists the exponential-backoff option") {
    val result =
      Prompt(mcpSessionsOpener = testMcpSessionsOpener, mcpSessionsCloser = testMcpSessionsCloser).test("--help")

    result.output shouldContain "--exponential-backoff"
  }

  test("retry options are passed to executor as RetryPolicy") {
    var capturedConfig: PromptRunConfig? = null
    val tmp = createTempFile("knosh-test", ".txt")
    tmp.writeText("hello")

    Prompt(
        executor = { _, _, _, _, config, _, _, _ ->
          capturedConfig = config
          "ok"
        },
        mcpSessionsOpener = testMcpSessionsOpener,
        mcpSessionsCloser = testMcpSessionsCloser,
      )
      .test(
        "--agentId test-prompt --max-retries 3 --retry-delay-ms 500 --exponential-backoff --promptFile ${tmp.toAbsolutePath()}"
      )

    capturedConfig?.retryPolicy shouldBe RetryPolicy(maxRetries = 3, retryDelayMs = 500, exponentialBackoff = true)
  }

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
    val tmp = createTempFile("knosh-test", ".txt")
    tmp.writeText("file content")

    val result = testPrompt { _, _ -> }.test("--agentId test-agent --promptFile ${tmp.toAbsolutePath()} some text")

    result.statusCode shouldBe 1
  }

  test("stdin fallback does not print hint when not in interactive terminal") {
    val original = System.`in`

    try {
      System.setIn("piped input".byteInputStream())
      var received = ""
      val result = testPrompt { prompt, _ -> received = prompt }.test("--agentId test-agent")

      result.statusCode shouldBe 0
      received shouldBe "piped input"
      result.output.contains("Ctrl") shouldBe false
    } finally {
      System.setIn(original)
    }
  }

  test("PromptedCommand uses NoOpSink when --log-dir is not supplied") {
    val tmp = createTempFile("knosh-test", ".txt")
    tmp.writeText("test")

    val result =
      KnoshCommand()
        .subcommands(
          Prompt(
            sinkFactory = { logDir, _ -> if (logDir != null) TestSink() else NoOpSink() },
            executor = { _, _, _, _, _, _, _, _ -> "ok" },
            mcpSessionsOpener = testMcpSessionsOpener,
            mcpSessionsCloser = testMcpSessionsCloser,
          )
        )
        .test("prompt --agentId test-agent --promptFile ${tmp.toAbsolutePath()}")

    result.statusCode shouldBe 0
  }

  test("prompt --help lists the --temperature option") {
    val result =
      Prompt(mcpSessionsOpener = testMcpSessionsOpener, mcpSessionsCloser = testMcpSessionsCloser).test("--help")

    result.output shouldContain "--temperature"
  }

  test("--temperature value is passed to executor as config.temperature") {
    var capturedTemperature: Double? = null
    val tmp = createTempFile("knosh-test", ".txt")
    tmp.writeText("hello")

    Prompt(
        executor = { _, _, _, config, _, _, _, _ ->
          capturedTemperature = config.temperature
          "ok"
        },
        mcpSessionsOpener = testMcpSessionsOpener,
        mcpSessionsCloser = testMcpSessionsCloser,
      )
      .test("--agentId test-prompt --temperature 0.3 --promptFile ${tmp.toAbsolutePath()}")

    capturedTemperature shouldBe 0.3
  }

  test("without --temperature flag executor receives null config.temperature") {
    var capturedTemperature: Double? = -1.0
    val tmp = createTempFile("knosh-test", ".txt")
    tmp.writeText("hello")

    Prompt(
        executor = { _, _, _, config, _, _, _, _ ->
          capturedTemperature = config.temperature
          "ok"
        },
        mcpSessionsOpener = testMcpSessionsOpener,
        mcpSessionsCloser = testMcpSessionsCloser,
      )
      .test("--agentId test-prompt --promptFile ${tmp.toAbsolutePath()}")

    capturedTemperature shouldBe null
  }

  test("stdinSubmitHint returns Ctrl+D hint for mac") {
    Prompt(mcpSessionsOpener = testMcpSessionsOpener, mcpSessionsCloser = testMcpSessionsCloser)
      .stdinSubmitHint("mac os x") shouldBe "Enter then Ctrl+D"
  }

  test("stdinSubmitHint returns Ctrl+D hint for linux") {
    Prompt(mcpSessionsOpener = testMcpSessionsOpener, mcpSessionsCloser = testMcpSessionsCloser)
      .stdinSubmitHint("linux-gnu") shouldBe "Enter then Ctrl+D"
  }

  test("stdinSubmitHint returns Ctrl+Z hint for windows") {
    Prompt(mcpSessionsOpener = testMcpSessionsOpener, mcpSessionsCloser = testMcpSessionsCloser)
      .stdinSubmitHint("windows 11") shouldBe "Ctrl+Z then Enter"
  }

  test("stdinSubmitHint returns combined hint for unknown OS") {
    Prompt(mcpSessionsOpener = testMcpSessionsOpener, mcpSessionsCloser = testMcpSessionsCloser)
      .stdinSubmitHint("freebsd") shouldBe "Enter then Ctrl+D (macOS/Linux) or Ctrl+Z then Enter (Windows)"
  }

  test("executor metrics callback is invoked when provided") {
    val metrics = AgentRunMetrics(null, null, 1, 0, 100L)
    val tmp = createTempFile("knosh-test", ".txt")
    tmp.writeText("hello")

    val result =
      Prompt(
          executor = { _, _, _, _, _, _, onMetrics, _ ->
            onMetrics?.invoke(metrics)
            "ok"
          },
          mcpSessionsOpener = testMcpSessionsOpener,
          mcpSessionsCloser = testMcpSessionsCloser,
        )
        .test("--agentId test-agent --promptFile ${tmp.toAbsolutePath()}")

    result.statusCode shouldBe 0
  }

  test("benchmark summary is printed to stderr when --benchmark is set and interactive") {
    val metrics = AgentRunMetrics(null, null, 2, 1, 1500L)
    val result =
      Prompt(
          interactive = true,
          executor = { _, _, _, _, _, _, onMetrics, _ ->
            onMetrics?.invoke(metrics)
            "ok"
          },
          mcpSessionsOpener = testMcpSessionsOpener,
          mcpSessionsCloser = testMcpSessionsCloser,
        )
        .test("--agentId test-agent --benchmark the prompt")

    result.stderr shouldContain "---"
    result.stderr shouldContain "2 LLM calls · 1 tool call · 1.5 seconds"
  }

  test("no benchmark summary when --benchmark is absent even if interactive") {
    val metrics = AgentRunMetrics(null, null, 2, 1, 1500L)
    val result =
      Prompt(
          interactive = true,
          executor = { _, _, _, _, _, _, onMetrics, _ ->
            onMetrics?.invoke(metrics)
            "ok"
          },
          mcpSessionsOpener = testMcpSessionsOpener,
          mcpSessionsCloser = testMcpSessionsCloser,
        )
        .test("--agentId test-agent the prompt")

    result.stderr shouldNotContain "---"
  }

  test("no benchmark summary when --benchmark is set but not interactive") {
    val metrics = AgentRunMetrics(null, null, 2, 1, 1500L)
    val result =
      Prompt(
          interactive = false,
          executor = { _, _, _, _, _, _, onMetrics, _ ->
            onMetrics?.invoke(metrics)
            "ok"
          },
          mcpSessionsOpener = testMcpSessionsOpener,
          mcpSessionsCloser = testMcpSessionsCloser,
        )
        .test("--agentId test-agent --benchmark the prompt")

    result.stderr shouldNotContain "---"
  }

  test("onStatus is provided to the executor and usable when interactive") {
    var receivedOnStatus: ((AgentStatus) -> Unit)? = null
    val result =
      Prompt(
          interactive = true,
          executor = { _, _, _, _, _, _, _, onStatus ->
            receivedOnStatus = onStatus
            onStatus?.invoke(AgentStatus.CallingModel)
            "ok"
          },
          mcpSessionsOpener = testMcpSessionsOpener,
          mcpSessionsCloser = testMcpSessionsCloser,
        )
        .test("--agentId test-agent the prompt")

    result.statusCode shouldBe 0
    (receivedOnStatus != null) shouldBe true
  }

  test("onStatus is null when not interactive") {
    var receivedOnStatus: ((AgentStatus) -> Unit)? = null

    Prompt(
        interactive = false,
        executor = { _, _, _, _, _, _, _, onStatus ->
          receivedOnStatus = onStatus
          "ok"
        },
        mcpSessionsOpener = testMcpSessionsOpener,
        mcpSessionsCloser = testMcpSessionsCloser,
      )
      .test("--agentId test-agent the prompt")

    (receivedOnStatus == null) shouldBe true
  }
}
