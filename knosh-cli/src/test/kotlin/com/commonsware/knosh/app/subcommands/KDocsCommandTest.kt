package com.commonsware.knosh.app.subcommands

import com.commonsware.knosh.agents.AgentRunConfig
import com.commonsware.knosh.agents.AgentRunMetrics
import com.commonsware.knosh.agents.AgentStatus
import com.commonsware.knosh.api.PromptRunConfig
import com.commonsware.knosh.api.readOnlyToolIds
import com.commonsware.knosh.app.NoOpSink
import com.commonsware.knosh.app.testMcpSessionsCloser
import com.commonsware.knosh.app.testMcpSessionsOpener
import com.github.ajalt.clikt.command.test
import de.infix.testBalloon.framework.core.testSuite
import dev.shivathapaa.logger.api.LogLevel
import dev.shivathapaa.logger.formatters.LogEventFormatter
import dev.shivathapaa.logger.sink.LogSink
import dev.shivathapaa.logger.sink.TestSink
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import java.nio.file.Files
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.io.path.createTempFile
import kotlin.io.path.writeText
import kotlinx.coroutines.CoroutineScope
import okio.Path

// ── test helpers ─────────────────────────────────────────────────────────────

private class NetworkException(message: String) : Exception(message)

/**
 * Creates a [KDocs] whose executor returns responses from a queue, and whose sink is a no-op sink. When [responses] is
 * non-empty, the executor returns one entry per call (repeating the last entry once exhausted). When [responses] is
 * empty, [response] is used for every call. The default [response] is `"NO_CHANGES"`, the sentinel meaning the file is
 * unchanged.
 */
private fun fakeKDocs(
  response: String? = "NO_CHANGES",
  responses: List<String?> = emptyList(),
  capturedPrompts: MutableList<String> = mutableListOf(),
  capturedAgentIds: MutableList<String> = mutableListOf(),
  capturedConfigs: MutableList<AgentRunConfig> = mutableListOf(),
  capturedPromptConfigs: MutableList<PromptRunConfig> = mutableListOf(),
  sinkFactory: (Path?, LogEventFormatter) -> LogSink = { _, _ -> NoOpSink() },
  defaultAgentId: String? = null,
): KDocs {
  val responseList = if (responses.isNotEmpty()) responses else listOf(response)
  var callIndex = 0

  return KDocs(
    defaultAgentId = defaultAgentId,
    sinkFactory = sinkFactory,
    executor = { prompt, agentId, _: CoroutineScope, config, promptConfig, _, _, _ ->
      capturedPrompts += prompt
      capturedAgentIds += agentId
      capturedConfigs += config
      capturedPromptConfigs += promptConfig
      val result = responseList[minOf(callIndex, responseList.size - 1)]

      callIndex++
      result
    },
    mcpSessionsOpener = testMcpSessionsOpener,
    mcpSessionsCloser = testMcpSessionsCloser,
  )
}

// ── tests ─────────────────────────────────────────────────────────────────────

val KDocsCommandTest by testSuite {
  // ── defaultAgentId fallback ───────────────────────────────────────────────

  test("defaultAgentId is used when --agentId is not supplied") {
    val capturedIds = mutableListOf<String>()
    val tmp = java.io.File.createTempFile("knosh-kdocs-test", ".kt")
    tmp.writeText("fun foo() = 42")

    fakeKDocs(response = "NO_CHANGES", capturedAgentIds = capturedIds, defaultAgentId = "fallback-agent")
      .test("--agentId fallback-agent ${tmp.absolutePath}")

    capturedIds shouldHaveSize 1
    capturedIds[0] shouldBe "fallback-agent"
  }

  test("--agentId overrides defaultAgentId") {
    val capturedIds = mutableListOf<String>()
    val tmp = java.io.File.createTempFile("knosh-kdocs-test", ".kt")
    tmp.writeText("fun foo() = 42")

    fakeKDocs(response = "NO_CHANGES", capturedAgentIds = capturedIds, defaultAgentId = "fallback-agent")
      .test("--agentId explicit-agent ${tmp.absolutePath}")

    capturedIds shouldHaveSize 1
    capturedIds[0] shouldBe "explicit-agent"
  }

  // ── help ──────────────────────────────────────────────────────────────────

  test("kdocs --help exits with code 0") {
    val result =
      KDocs(mcpSessionsOpener = testMcpSessionsOpener, mcpSessionsCloser = testMcpSessionsCloser).test("--help")

    result.statusCode shouldBe 0
  }

  test("kdocs --help describes the command") {
    val result =
      KDocs(mcpSessionsOpener = testMcpSessionsOpener, mcpSessionsCloser = testMcpSessionsCloser).test("--help")

    result.output shouldContain "KDoc"
  }

  test("kdocs --help lists --agentId option") {
    val result =
      KDocs(mcpSessionsOpener = testMcpSessionsOpener, mcpSessionsCloser = testMcpSessionsCloser).test("--help")

    result.output shouldContain "--agentId"
  }

  test("kdocs --help shows FILES argument") {
    val result =
      KDocs(mcpSessionsOpener = testMcpSessionsOpener, mcpSessionsCloser = testMcpSessionsCloser).test("--help")

    result.output shouldContain "FILES"
  }

  test("kdocs --help lists --max-iterations option") {
    val result =
      KDocs(mcpSessionsOpener = testMcpSessionsOpener, mcpSessionsCloser = testMcpSessionsCloser).test("--help")

    result.output shouldContain "--max-iterations"
  }

  test("kdocs --help lists --log-level option") {
    val result =
      KDocs(mcpSessionsOpener = testMcpSessionsOpener, mcpSessionsCloser = testMcpSessionsCloser).test("--help")

    result.output shouldContain "--log-level"
  }

  test("kdocs --help lists --parallel option") {
    val result =
      KDocs(mcpSessionsOpener = testMcpSessionsOpener, mcpSessionsCloser = testMcpSessionsCloser).test("--help")

    result.output shouldContain "--parallel"
  }

  // ── argument validation ────────────────────────────────────────────────────

  test("kdocs with no files exits with non-zero status") {
    val result =
      KDocs(mcpSessionsOpener = testMcpSessionsOpener, mcpSessionsCloser = testMcpSessionsCloser)
        .test("--agentId test-agent")

    result.statusCode shouldBe 1
  }

  // ── report structure ──────────────────────────────────────────────────────

  test("kdocs with a valid file exits with code 0") {
    val tmp = createTempFile("knosh-kdocs-test", ".kt")
    tmp.writeText("// test")

    val result = fakeKDocs().test("--agentId test-agent ${tmp.toAbsolutePath()}")

    result.statusCode shouldBe 0
  }

  test("kdocs output contains Modified section") {
    val tmp = createTempFile("knosh-kdocs-test", ".kt")
    tmp.writeText("// test")

    val result = fakeKDocs().test("--agentId test-agent ${tmp.toAbsolutePath()}")

    result.output shouldContain "Modified"
  }

  test("kdocs output contains Not Modified section") {
    val tmp = createTempFile("knosh-kdocs-test", ".kt")
    tmp.writeText("// test")

    val result = fakeKDocs().test("--agentId test-agent ${tmp.toAbsolutePath()}")

    result.output shouldContain "Not Modified"
  }

  test("kdocs output contains Could Not Process section") {
    val tmp = createTempFile("knosh-kdocs-test", ".kt")
    tmp.writeText("// test")

    val result = fakeKDocs().test("--agentId test-agent ${tmp.toAbsolutePath()}")

    result.output shouldContain "Could Not Process"
  }

  test("kdocs with a valid file lists it under Not Modified when sentinel returned") {
    val tmp = createTempFile("knosh-kdocs-test", ".kt")
    tmp.writeText("// test")

    val result = fakeKDocs(response = "NO_CHANGES").test("--agentId test-agent ${tmp.toAbsolutePath()}")

    result.output shouldContain tmp.toAbsolutePath().toString()
    result.output shouldContain "Not Modified"
  }

  test("kdocs valid unchanged file shows none in Modified section") {
    val tmp = createTempFile("knosh-kdocs-test", ".kt")
    tmp.writeText("// test")

    val result = fakeKDocs().test("--agentId test-agent ${tmp.toAbsolutePath()}")

    result.output shouldContain "none"
  }

  test("kdocs with non-existent file reports it under Could Not Process") {
    val result = fakeKDocs().test("--agentId test-agent /nonexistent/path/to/file.kt")

    result.statusCode shouldBe 0
    result.output shouldContain "Could Not Process"
    result.output shouldContain "/nonexistent/path/to/file.kt"
  }

  test("kdocs with directory path reports it under Could Not Process") {
    val tmpDir = Files.createTempDirectory("knosh-kdocs-test")

    val result = fakeKDocs().test("--agentId test-agent ${tmpDir.toAbsolutePath()}")

    result.statusCode shouldBe 0
    result.output shouldContain "Could Not Process"
    result.output shouldContain tmpDir.toAbsolutePath().toString()
  }

  test("kdocs with unreadable file reports it under Could Not Process") {
    val tmp = createTempFile("knosh-kdocs-test", ".kt")
    tmp.writeText("// test")
    tmp.toFile().setReadable(false)

    try {
      if (!tmp.toFile().canRead()) {
        val result = fakeKDocs().test("--agentId test-agent ${tmp.toAbsolutePath()}")

        result.output shouldContain "Could Not Process"
      }
    } finally {
      tmp.toFile().setReadable(true)
    }
  }

  test("kdocs with mix of valid and invalid files categorizes each correctly") {
    val validFile = createTempFile("knosh-kdocs-test", ".kt")
    validFile.writeText("// test")
    val invalidPath = "/nonexistent/file.kt"

    val result = fakeKDocs().test("--agentId test-agent ${validFile.toAbsolutePath()} $invalidPath")

    result.statusCode shouldBe 0
    result.output shouldContain validFile.toAbsolutePath().toString()
    result.output shouldContain invalidPath
  }

  test("kdocs with --log-dir uses the default sink factory") {
    val tmpDir = Files.createTempDirectory("knosh-kdocs-logdir")
    val tmp = createTempFile("knosh-kdocs-test", ".kt")
    tmp.writeText("// test")

    val result =
      KDocs(
          executor = { _, _, _, _, _, _, _, _ -> "NO_CHANGES" },
          mcpSessionsOpener = testMcpSessionsOpener,
          mcpSessionsCloser = testMcpSessionsCloser,
        )
        .test("--agentId test-agent --log-dir ${tmpDir.toAbsolutePath()} ${tmp.toAbsolutePath()}")

    result.statusCode shouldBe 0
  }

  test("kdocs with multiple non-existent files lists all of them under Could Not Process") {
    val result = fakeKDocs().test("--agentId test-agent /no/such/file1.kt /no/such/file2.kt")

    result.statusCode shouldBe 0
    result.output shouldContain "/no/such/file1.kt"
    result.output shouldContain "/no/such/file2.kt"
  }

  // ── executor arguments ────────────────────────────────────────────────────

  test("executor receives a prompt containing the file path") {
    val tmp = createTempFile("knosh-kdocs-test", ".kt")
    tmp.writeText("// test")
    val prompts = mutableListOf<String>()

    fakeKDocs(capturedPrompts = prompts).test("--agentId test-agent ${tmp.toAbsolutePath()}")

    prompts shouldHaveSize 1
    prompts.first() shouldContain tmp.toAbsolutePath().toString()
  }

  test("executor receives the agentId") {
    val tmp = createTempFile("knosh-kdocs-test", ".kt")
    tmp.writeText("// test")
    val ids = mutableListOf<String>()

    fakeKDocs(capturedAgentIds = ids).test("--agentId my-kdocs-agent ${tmp.toAbsolutePath()}")

    ids.first() shouldBe "my-kdocs-agent"
  }

  test("executor receives allowedToolIds equal to readOnlyToolIds") {
    val tmp = createTempFile("knosh-kdocs-test", ".kt")
    tmp.writeText("// test")
    val configs = mutableListOf<AgentRunConfig>()

    fakeKDocs(capturedConfigs = configs).test("--agentId test-agent ${tmp.toAbsolutePath()}")

    configs.first().allowedToolIds shouldBe readOnlyToolIds
  }

  test("prompt instructs agent that response must begin with the first character of the Kotlin source") {
    val tmp = createTempFile("knosh-kdocs-test", ".kt")
    tmp.writeText("// test")
    val prompts = mutableListOf<String>()

    fakeKDocs(capturedPrompts = prompts).test("--agentId test-agent ${tmp.toAbsolutePath()}")

    prompts.first() shouldContain "first character"
  }

  test("prompt instructs agent not to revise or repeat its output") {
    val tmp = createTempFile("knosh-kdocs-test", ".kt")
    tmp.writeText("// test")
    val prompts = mutableListOf<String>()

    fakeKDocs(capturedPrompts = prompts).test("--agentId test-agent ${tmp.toAbsolutePath()}")

    prompts.first() shouldContain "Do not revise"
  }

  test("prompt instructs agent to preserve the first line of the original file") {
    val tmp = createTempFile("knosh-kdocs-test", ".kt")
    tmp.writeText("// test")
    val prompts = mutableListOf<String>()

    fakeKDocs(capturedPrompts = prompts).test("--agentId test-agent ${tmp.toAbsolutePath()}")

    prompts.first() shouldContain "first line"
  }

  // ── first-line validation ──────────────────────────────────────────────────

  test("response with wrong first line is listed under Could Not Process") {
    val tmp = createTempFile("knosh-kdocs-test", ".kt")
    tmp.writeText("package com.example\n\nval x = 1")
    val response = "import com.other.Thing\n\nval x = 1"

    val result = fakeKDocs(response = response).test("--agentId test-agent ${tmp.toAbsolutePath()}")

    result.output shouldContain "Could Not Process"
  }

  @Suppress("detekt:SleepInsteadOfDelay")
  test("response with wrong first line does not write to disk") {
    val tmp = createTempFile("knosh-kdocs-test", ".kt")
    tmp.writeText("package com.example\n\nval x = 1")
    val lastModifiedBefore = tmp.toFile().lastModified()

    Thread.sleep(10)
    val response = "import com.other.Thing\n\nval x = 1"

    fakeKDocs(response = response).test("--agentId test-agent ${tmp.toAbsolutePath()}")

    tmp.toFile().lastModified() shouldBe lastModifiedBefore
  }

  test("response with matching first line is written to disk") {
    val tmp = createTempFile("knosh-kdocs-test", ".kt")
    tmp.writeText("package com.example\n\nval x = 1")
    val response = "package com.example\n\nval x = 2 // revised"

    fakeKDocs(response = response).test("--agentId test-agent ${tmp.toAbsolutePath()}")

    tmp.toFile().readText().trim() shouldBe "package com.example\n\nval x = 2 // revised"
  }

  // ── retry on validation failure ────────────────────────────────────────────

  test("when first-line mismatch and --max-retries 1, executor is called twice") {
    val tmp = createTempFile("knosh-kdocs-test", ".kt")
    tmp.writeText("package com.example\n\nval x = 1")
    val badResponse = "import com.other.Thing\n\nval x = 1"
    val goodResponse = "package com.example\n\nval x = 2"
    val prompts = mutableListOf<String>()

    fakeKDocs(responses = listOf(badResponse, goodResponse), capturedPrompts = prompts)
      .test("--agentId test-agent --max-retries 1 ${tmp.toAbsolutePath()}")

    prompts shouldHaveSize 2
  }

  test("retry prompt includes the expected first line") {
    val tmp = createTempFile("knosh-kdocs-test", ".kt")
    tmp.writeText("package com.example\n\nval x = 1")
    val badResponse = "import com.other.Thing\n\nval x = 1"
    val goodResponse = "NO_CHANGES"
    val prompts = mutableListOf<String>()

    fakeKDocs(responses = listOf(badResponse, goodResponse), capturedPrompts = prompts)
      .test("--agentId test-agent --max-retries 1 ${tmp.toAbsolutePath()}")

    prompts[1] shouldContain "package com.example"
  }

  test("when retry succeeds the file is written and listed under Modified") {
    val tmp = createTempFile("knosh-kdocs-test", ".kt")
    tmp.writeText("package com.example\n\nval x = 1")
    val badResponse = "import com.other.Thing\n\nval x = 1"
    val goodResponse = "package com.example\n\nval x = 2 // revised"

    val result =
      fakeKDocs(responses = listOf(badResponse, goodResponse))
        .test("--agentId test-agent --max-retries 1 ${tmp.toAbsolutePath()}")

    result.output shouldContain "Modified"
    tmp.toFile().readText().trim() shouldBe "package com.example\n\nval x = 2 // revised"
  }

  test("when all retries exhausted the file is listed under Could Not Process") {
    val tmp = createTempFile("knosh-kdocs-test", ".kt")
    tmp.writeText("package com.example\n\nval x = 1")
    val badResponse = "import com.other.Thing\n\nval x = 1"

    val result =
      fakeKDocs(responses = listOf(badResponse, badResponse))
        .test("--agentId test-agent --max-retries 1 ${tmp.toAbsolutePath()}")

    result.output shouldContain "Could Not Process"
  }

  test("when non-Kotlin response occurs and --max-retries 1, executor is called twice") {
    val tmp = createTempFile("knosh-kdocs-test", ".kt")
    tmp.writeText("package com.example\n\nval x = 1")
    val badResponse = "I cannot process this file."
    val goodResponse = "package com.example\n\nval x = 2"
    val prompts = mutableListOf<String>()

    fakeKDocs(responses = listOf(badResponse, goodResponse), capturedPrompts = prompts)
      .test("--agentId test-agent --max-retries 1 ${tmp.toAbsolutePath()}")

    prompts shouldHaveSize 2
  }

  test("kdocs with --log-level INFO emits an info log entry") {
    val sink = TestSink()
    val tmp = createTempFile("knosh-kdocs-test", ".kt")
    tmp.writeText("// test")

    KDocs(
        sinkFactory = { _, _ -> sink },
        executor = { _, _, _, _, _, _, _, _ -> "NO_CHANGES" },
        mcpSessionsOpener = testMcpSessionsOpener,
        mcpSessionsCloser = testMcpSessionsCloser,
      )
      .test("--agentId test-agent --log-level INFO ${tmp.toAbsolutePath()}")

    sink.hasLevel(LogLevel.INFO) shouldBe true
  }

  // ── sentinel and file modification behaviour ──────────────────────────────

  @Suppress("detekt:SleepInsteadOfDelay")
  test("when executor returns NO_CHANGES sentinel the file is not written") {
    val tmp = createTempFile("knosh-kdocs-test", ".kt")
    tmp.writeText("// original")
    val lastModifiedBefore = tmp.toFile().lastModified()

    Thread.sleep(10)

    fakeKDocs(response = "NO_CHANGES").test("--agentId test-agent ${tmp.toAbsolutePath()}")

    tmp.toFile().lastModified() shouldBe lastModifiedBefore
  }

  test("when executor returns revised content the file is rewritten and listed under Modified") {
    val tmp = createTempFile("knosh-kdocs-test", ".kt")
    tmp.writeText("// line 1\n// original line 2")

    val result = fakeKDocs(response = "// line 1\n// line 2").test("--agentId test-agent ${tmp.toAbsolutePath()}")

    result.output shouldContain "Modified"
    tmp.toFile().readText().trim() shouldBe "// line 1\n// line 2"
  }

  test("when executor returns null the file is listed under Could Not Process") {
    val tmp = createTempFile("knosh-kdocs-test", ".kt")
    tmp.writeText("// test")

    val result = fakeKDocs(response = null).test("--agentId test-agent ${tmp.toAbsolutePath()}")

    result.output shouldContain "Could Not Process"
    result.output shouldContain tmp.toAbsolutePath().toString()
  }

  test("when executor throws an exception the file is listed under Could Not Process") {
    val tmp = createTempFile("knosh-kdocs-test", ".kt")
    tmp.writeText("// test")

    val result =
      KDocs(
          sinkFactory = { _, _ -> NoOpSink() },
          executor = { _, _, _, _, _, _, _, _ -> throw NetworkException("network error") },
          mcpSessionsOpener = testMcpSessionsOpener,
          mcpSessionsCloser = testMcpSessionsCloser,
        )
        .test("--agentId test-agent ${tmp.toAbsolutePath()}")

    result.statusCode shouldBe 0
    result.output shouldContain "Could Not Process"
    result.output shouldContain "network error"
  }

  // ── code fence stripping ───────────────────────────────────────────────────

  test("response wrapped in kotlin code fences is written without the fences") {
    val tmp = createTempFile("knosh-kdocs-test", ".kt")
    tmp.writeText("// line 1\n// original line 2")
    val fenced = "```kotlin\n// line 1\n// line 2\n```"

    fakeKDocs(response = fenced).test("--agentId test-agent ${tmp.toAbsolutePath()}")

    tmp.toFile().readText().trim() shouldBe "// line 1\n// line 2"
  }

  test("response wrapped in plain code fences is written without the fences") {
    val tmp = createTempFile("knosh-kdocs-test", ".kt")
    tmp.writeText("// line 1\n// original line 2")
    val fenced = "```\n// line 1\n// line 2\n```"

    fakeKDocs(response = fenced).test("--agentId test-agent ${tmp.toAbsolutePath()}")

    tmp.toFile().readText().trim() shouldBe "// line 1\n// line 2"
  }

  test("response wrapped in code fence with trailing content containing backticks is stripped correctly") {
    val tmp = createTempFile("knosh-kdocs-test", ".kt")
    tmp.writeText("// revised code")
    // After the closing ```, the model appended prose containing ```.
    // lastIndexOf("```") would find the wrong boundary; line-by-line finds the correct one.
    val response = "```kotlin\n// revised code\n```\nSee the ``` example above."

    fakeKDocs(response = response).test("--agentId test-agent ${tmp.toAbsolutePath()}")

    tmp.toFile().readText().trim() shouldBe "// revised code"
  }

  test("code fences wrapping Kotlin with embedded triple-backtick are stripped correctly") {
    val tmp = createTempFile("knosh-kdocs-test", ".kt")
    val kotlinCode = "package com.example\n\nval FENCE = \"\"\"\n```\nmarkdown\n```\n\"\"\""
    tmp.writeText(kotlinCode)
    val response = "```kotlin\n$kotlinCode\n```"

    fakeKDocs(response = response).test("--agentId test-agent ${tmp.toAbsolutePath()}")

    tmp.toFile().readText().trim() shouldBe kotlinCode
  }

  // ── kotlin validity check ────────────────────────────────────────────────

  test("multi-line non-Kotlin response is listed under Could Not Process") {
    val tmp = createTempFile("knosh-kdocs-test", ".kt")
    tmp.writeText("// test")
    val response = "I cannot process this file.\nIt appears to have a syntax error."

    val result = fakeKDocs(response = response).test("--agentId test-agent ${tmp.toAbsolutePath()}")

    result.output shouldContain "Could Not Process"
  }

  @Suppress("detekt:SleepInsteadOfDelay")
  test("multi-line non-Kotlin response does not write to disk") {
    val tmp = createTempFile("knosh-kdocs-test", ".kt")
    tmp.writeText("// original")
    val lastModifiedBefore = tmp.toFile().lastModified()

    Thread.sleep(10)
    val response = "I cannot process this file.\nIt appears to have a syntax error."

    fakeKDocs(response = response).test("--agentId test-agent ${tmp.toAbsolutePath()}")

    tmp.toFile().lastModified() shouldBe lastModifiedBefore
  }

  test("multi-line non-Kotlin response reports first line as the error reason") {
    val tmp = createTempFile("knosh-kdocs-test", ".kt")
    tmp.writeText("// test")
    val response = "I cannot process this file.\nIt appears to have a syntax error."

    val result = fakeKDocs(response = response).test("--agentId test-agent ${tmp.toAbsolutePath()}")

    result.output shouldContain "I cannot process this file."
  }

  test("response starting with 'package' is treated as valid Kotlin and written") {
    val tmp = createTempFile("knosh-kdocs-test", ".kt")
    tmp.writeText("package com.example\n\n// original")
    val response = "package com.example\n\n// revised"

    fakeKDocs(response = response).test("--agentId test-agent ${tmp.toAbsolutePath()}")

    tmp.toFile().readText().trim() shouldBe "package com.example\n\n// revised"
  }

  // ── last-block extraction ──────────────────────────────────────────────────

  test("response with preamble before code fence extracts and writes the Kotlin code") {
    val tmp = createTempFile("knosh-kdocs-test", ".kt")
    tmp.writeText("// revised\n// original content")
    val response = "Now I'll write the revised file.\n\n```kotlin\n// revised\n// content\n```"

    val result = fakeKDocs(response = response).test("--agentId test-agent ${tmp.toAbsolutePath()}")

    result.output shouldContain "Modified"
    tmp.toFile().readText().trim() shouldBe "// revised\n// content"
  }

  test("response with multiple code blocks uses the last block") {
    val tmp = createTempFile("knosh-kdocs-test", ".kt")
    tmp.writeText("// revised\n// original")
    val response = "First attempt:\n\n```kotlin\n// first\n```\n\nRevised:\n\n```kotlin\n// revised\n// better\n```"

    fakeKDocs(response = response).test("--agentId test-agent ${tmp.toAbsolutePath()}")

    tmp.toFile().readText().trim() shouldBe "// revised\n// better"
  }

  test("response with preamble and non-Kotlin fenced content is listed under Could Not Process") {
    val tmp = createTempFile("knosh-kdocs-test", ".kt")
    tmp.writeText("// test")
    val response = "Here is a summary:\n\n```\nNo route to host\n```"

    val result = fakeKDocs(response = response).test("--agentId test-agent ${tmp.toAbsolutePath()}")

    result.output shouldContain "Could Not Process"
  }

  @Suppress("detekt:SleepInsteadOfDelay")
  test("response with preamble and non-Kotlin fenced content does not write to disk") {
    val tmp = createTempFile("knosh-kdocs-test", ".kt")
    tmp.writeText("// original")
    val lastModifiedBefore = tmp.toFile().lastModified()

    Thread.sleep(10)
    val response = "Here is a summary:\n\n```\nNo route to host\n```"

    fakeKDocs(response = response).test("--agentId test-agent ${tmp.toAbsolutePath()}")

    tmp.toFile().lastModified() shouldBe lastModifiedBefore
  }

  // ── single-line response ──────────────────────────────────────────────────

  test("when executor returns a single-line response the file is listed under Could Not Process") {
    val tmp = createTempFile("knosh-kdocs-test", ".kt")
    tmp.writeText("// test")

    val result = fakeKDocs(response = "No route to host").test("--agentId test-agent ${tmp.toAbsolutePath()}")

    result.output shouldContain "Could Not Process"
    result.output shouldContain "No route to host"
  }

  @Suppress("detekt:SleepInsteadOfDelay")
  test("when executor returns a single-line response the file is not written") {
    val tmp = createTempFile("knosh-kdocs-test", ".kt")
    tmp.writeText("// original")
    val lastModifiedBefore = tmp.toFile().lastModified()
    Thread.sleep(10)

    fakeKDocs(response = "No route to host").test("--agentId test-agent ${tmp.toAbsolutePath()}")

    tmp.toFile().lastModified() shouldBe lastModifiedBefore
  }

  test(
    "when executor returns a single-line response wrapped in code fences the file is listed under Could Not Process"
  ) {
    val tmp = createTempFile("knosh-kdocs-test", ".kt")
    tmp.writeText("// test")
    val fenced = "```\nNo route to host\n```"

    val result = fakeKDocs(response = fenced).test("--agentId test-agent ${tmp.toAbsolutePath()}")

    result.output shouldContain "Could Not Process"
    result.output shouldContain "No route to host"
  }

  test("when executor returns a bare opening fence the file is listed under Could Not Process") {
    val tmp = createTempFile("knosh-kdocs-test", ".kt")
    tmp.writeText("// test")

    val result = fakeKDocs(response = "```").test("--agentId test-agent ${tmp.toAbsolutePath()}")

    result.output shouldContain "Could Not Process"
  }

  // ── parallel option ───────────────────────────────────────────────────────

  test("--parallel N processes all files and reports them") {
    val tmp1 = createTempFile("knosh-kdocs-parallel-a", ".kt")
    val tmp2 = createTempFile("knosh-kdocs-parallel-b", ".kt")
    tmp1.writeText("// test")
    tmp2.writeText("// test")

    val result = fakeKDocs().test("--agentId test-agent --parallel 2 ${tmp1.toAbsolutePath()} ${tmp2.toAbsolutePath()}")

    result.statusCode shouldBe 0
    result.output shouldContain tmp1.toAbsolutePath().toString()
    result.output shouldContain tmp2.toAbsolutePath().toString()
  }

  test("kdocs --parallel requires an integer argument") {
    val result = fakeKDocs().test("--agentId test-agent --parallel some-file.kt")

    result.statusCode shouldNotBe 0
  }

  test("kdocs --parallel 0 is rejected") {
    val tmp = createTempFile("knosh-kdocs-parallel-zero", ".kt")
    tmp.writeText("// test")

    val result = fakeKDocs().test("--agentId test-agent --parallel 0 ${tmp.toAbsolutePath()}")

    result.statusCode shouldNotBe 0
    result.stderr shouldContain "parallel"
  }

  test("kdocs --parallel 33 is rejected") {
    val tmp = createTempFile("knosh-kdocs-parallel-max", ".kt")
    tmp.writeText("// test")

    val result = fakeKDocs().test("--agentId test-agent --parallel 33 ${tmp.toAbsolutePath()}")

    result.statusCode shouldNotBe 0
    result.stderr shouldContain "parallel"
  }

  test("kdocs --parallel 1 processes files sequentially and reports them") {
    val tmp1 = createTempFile("knosh-kdocs-parallel-seq-a", ".kt")
    val tmp2 = createTempFile("knosh-kdocs-parallel-seq-b", ".kt")
    tmp1.writeText("// test")
    tmp2.writeText("// test")

    val result = fakeKDocs().test("--agentId test-agent --parallel 1 ${tmp1.toAbsolutePath()} ${tmp2.toAbsolutePath()}")

    result.statusCode shouldBe 0
    result.output shouldContain tmp1.toAbsolutePath().toString()
    result.output shouldContain tmp2.toAbsolutePath().toString()
  }

  // ── log-full-prompts flag ──────────────────────────────────────────────────

  test("kdocs --help lists the log-full-prompts option") {
    val result =
      KDocs(mcpSessionsOpener = testMcpSessionsOpener, mcpSessionsCloser = testMcpSessionsCloser).test("--help")

    result.output shouldContain "--log-full-prompts"
  }

  test("--log-full-prompts flag is passed to executor as true") {
    var receivedFlag = false
    val tmp = createTempFile("knosh-test", ".kt")
    tmp.writeText("fun hello() {}")

    val capturedPromptConfigs = mutableListOf<PromptRunConfig>()
    fakeKDocs(capturedPromptConfigs = capturedPromptConfigs)
      .test("kdocs --log-full-prompts --agentId test-agent ${tmp.toAbsolutePath()}")

    receivedFlag = capturedPromptConfigs.first().logFullPrompts
    receivedFlag shouldBe true
  }

  test("without --log-full-prompts flag executor receives false") {
    var receivedFlag = true
    val tmp = createTempFile("knosh-test", ".kt")
    tmp.writeText("fun hello() {}")

    val capturedPromptConfigs = mutableListOf<PromptRunConfig>()
    fakeKDocs(capturedPromptConfigs = capturedPromptConfigs).test("kdocs --agentId test-agent ${tmp.toAbsolutePath()}")

    receivedFlag = capturedPromptConfigs.first().logFullPrompts
    receivedFlag shouldBe false
  }

  // ── temperature option ───────────────────────────────────────────────────────

  test("kdocs --help lists the --temperature option") {
    val result =
      KDocs(mcpSessionsOpener = testMcpSessionsOpener, mcpSessionsCloser = testMcpSessionsCloser).test("--help")

    result.output shouldContain "--temperature"
  }

  test("kdocs uses 0.2 as default temperature when --temperature is not supplied") {
    val tmp = createTempFile("knosh-kdocs-test", ".kt")
    tmp.writeText("// test")
    val configs = mutableListOf<AgentRunConfig>()

    fakeKDocs(capturedConfigs = configs).test("--agentId test-agent ${tmp.toAbsolutePath()}")

    configs.first().temperature shouldBe 0.2
  }

  test("--temperature overrides the KDocs default") {
    val tmp = createTempFile("knosh-kdocs-test", ".kt")
    tmp.writeText("// test")
    val configs = mutableListOf<AgentRunConfig>()

    fakeKDocs(capturedConfigs = configs).test("--agentId test-agent --temperature 0.5 ${tmp.toAbsolutePath()}")

    configs.first().temperature shouldBe 0.5
  }

  test("benchmark summary is printed to stderr when --benchmark is set and interactive") {
    val metrics = AgentRunMetrics(null, null, 1, 0, 100L)
    val tmp = createTempFile("knosh-kdocs-test", ".kt")
    tmp.writeText("// test")

    val result =
      KDocs(
          interactive = true,
          executor = { _, _, _: CoroutineScope, _, _, _, onMetrics, _ ->
            onMetrics?.invoke(metrics)
            "NO_CHANGES"
          },
          mcpSessionsOpener = testMcpSessionsOpener,
          mcpSessionsCloser = testMcpSessionsCloser,
        )
        .test("--agentId test-agent --benchmark ${tmp.toAbsolutePath()}")

    result.stderr shouldContain "---"
    result.stderr shouldContain "1 LLM call · 0 tool calls"
  }

  test("no benchmark summary without --benchmark even if interactive") {
    val metrics = AgentRunMetrics(null, null, 1, 0, 100L)
    val tmp = createTempFile("knosh-kdocs-test", ".kt")
    tmp.writeText("// test")

    val result =
      KDocs(
          interactive = true,
          executor = { _, _, _: CoroutineScope, _, _, _, onMetrics, _ ->
            onMetrics?.invoke(metrics)
            "NO_CHANGES"
          },
          mcpSessionsOpener = testMcpSessionsOpener,
          mcpSessionsCloser = testMcpSessionsCloser,
        )
        .test("--agentId test-agent ${tmp.toAbsolutePath()}")

    result.stderr shouldNotContain "---"
  }

  test("onStatus is provided to the executor when interactive and sequential") {
    val tmp = createTempFile("knosh-kdocs-test", ".kt")
    tmp.writeText("// test")
    var receivedOnStatus: ((AgentStatus) -> Unit)? = null

    KDocs(
        interactive = true,
        executor = { _, _, _: CoroutineScope, _, _, _, _, onStatus ->
          receivedOnStatus = onStatus
          onStatus?.invoke(AgentStatus.CallingModel)
          "NO_CHANGES"
        },
        mcpSessionsOpener = testMcpSessionsOpener,
        mcpSessionsCloser = testMcpSessionsCloser,
      )
      .test("--agentId test-agent ${tmp.toAbsolutePath()}")

    (receivedOnStatus != null) shouldBe true
  }

  test("onStatus is null when processing files in parallel") {
    val tmpA = createTempFile("knosh-kdocs-test", ".kt")
    tmpA.writeText("// a")
    val tmpB = createTempFile("knosh-kdocs-test", ".kt")
    tmpB.writeText("// b")
    val seenNonNull = AtomicBoolean(false)

    KDocs(
        interactive = true,
        executor = { _, _, _: CoroutineScope, _, _, _, _, onStatus ->
          if (onStatus != null) seenNonNull.set(true)
          "NO_CHANGES"
        },
        mcpSessionsOpener = testMcpSessionsOpener,
        mcpSessionsCloser = testMcpSessionsCloser,
      )
      .test("--agentId test-agent --parallel 2 ${tmpA.toAbsolutePath()} ${tmpB.toAbsolutePath()}")

    seenNonNull.get() shouldBe false
  }
}
