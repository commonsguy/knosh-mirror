package com.commonsware.koogler.app

import com.github.ajalt.clikt.command.test
import com.github.ajalt.clikt.core.subcommands
import de.infix.testBalloon.framework.core.testSuite
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import java.nio.file.Files

private fun testAgent(captured: (String) -> Unit): KooglerCommand.Agent {
  return KooglerCommand.Agent(
    executor = { prompt ->
      captured(prompt)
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

  test("default stdin reads from piped stdin") {
    val original = System.`in`
    try {
      System.setIn("hello from stdin".byteInputStream())
      var received = ""
      val result = testAgent { received = it }.test("")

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

    val result = testAgent { received = it }.test("--prompt ${tmp.toAbsolutePath()}")

    result.statusCode shouldBe 0
    received shouldBe "prompt from file"
  }

  test("--prompt - reads from stdin explicitly") {
    val original = System.`in`
    try {
      System.setIn("explicit stdin".byteInputStream())
      var received = ""
      val result = testAgent { received = it }.test("--prompt -")

      result.statusCode shouldBe 0
      received shouldBe "explicit stdin"
    } finally {
      System.setIn(original)
    }
  }

  test("prompt text is trimmed") {
    val original = System.`in`
    try {
      System.setIn("  trimmed  \n".byteInputStream())
      var received = ""
      testAgent { received = it }.test("")

      received shouldBe "trimmed"
    } finally {
      System.setIn(original)
    }
  }
}
