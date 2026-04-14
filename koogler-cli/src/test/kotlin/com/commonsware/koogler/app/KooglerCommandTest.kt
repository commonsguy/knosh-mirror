package com.commonsware.koogler.app

import com.github.ajalt.clikt.command.test
import com.github.ajalt.clikt.core.subcommands
import de.infix.testBalloon.framework.core.testSuite
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import java.nio.file.Files
import kotlinx.coroutines.CoroutineScope

private fun testAgent(captured: (String, String) -> Unit): KooglerCommand.Agent {
  return KooglerCommand.Agent(
    executor = { prompt, agentId, _: CoroutineScope ->
      captured(prompt, agentId)
      "ok"
    }
  )
}

val KooglerCommandTest by testSuite {
  test("root --help exits with code 0") {
    val result = KooglerCommand().subcommands(KooglerCommand.Agent()).test("--help")

    result.statusCode shouldBe 0
  }

  test("root --help output contains command name koogler") {
    val result = KooglerCommand().subcommands(KooglerCommand.Agent()).test("--help")

    result.output shouldContain "koogler"
  }

  test("root --help output lists agent subcommand") {
    val result = KooglerCommand().subcommands(KooglerCommand.Agent()).test("--help")

    result.output shouldContain "agent"
  }

  test("agent --help exits with code 0") {
    val result = KooglerCommand.Agent().test("--help")

    result.statusCode shouldBe 0
  }

  test("agent --help lists the prompt option") {
    val result = KooglerCommand.Agent().test("--help")

    result.output shouldContain "--prompt"
  }

  test("agent --help lists the id option") {
    val result = KooglerCommand.Agent().test("--help")

    result.output shouldContain "--id"
  }

  test("missing --id exits with non-zero status") {
    val result = KooglerCommand.Agent().test("")

    result.statusCode shouldBe 1
  }

  test("--id value is passed to executor") {
    var receivedId = ""
    val result = testAgent { _, agentId -> receivedId = agentId }.test("--id my-agent")

    result.statusCode shouldBe 0
    receivedId shouldBe "my-agent"
  }

  test("default stdin reads from piped stdin") {
    val original = System.`in`
    try {
      System.setIn("hello from stdin".byteInputStream())
      var received = ""
      val result = testAgent { prompt, _ -> received = prompt }.test("--id test-agent")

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

    val result = testAgent { prompt, _ -> received = prompt }.test("--id test-agent --prompt ${tmp.toAbsolutePath()}")

    result.statusCode shouldBe 0
    received shouldBe "prompt from file"
  }

  test("--prompt - reads from stdin explicitly") {
    val original = System.`in`
    try {
      System.setIn("explicit stdin".byteInputStream())
      var received = ""
      val result = testAgent { prompt, _ -> received = prompt }.test("--id test-agent --prompt -")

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
      testAgent { prompt, _ -> received = prompt }.test("--id test-agent")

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
}
