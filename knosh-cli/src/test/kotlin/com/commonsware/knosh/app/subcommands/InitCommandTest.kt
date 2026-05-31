package com.commonsware.knosh.app.subcommands

import com.commonsware.knosh.api.InitResult
import com.github.ajalt.clikt.command.test
import de.infix.testBalloon.framework.core.testSuite
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import java.nio.file.Files
import java.nio.file.Path

internal fun testInit(executor: (Boolean) -> InitResult): Init = Init(executor = executor)

val InitCommandTest by testSuite {
  test("init --help exits with code 0") {
    val result = Init().test("--help")

    result.statusCode shouldBe 0
  }

  test("init --help lists --global option") {
    val result = Init().test("--help")

    result.output shouldContain "--global"
  }

  test("init without --global calls executor with global=false") {
    var capturedGlobal: Boolean? = null
    val dir = Files.createTempDirectory("knosh-init-cli-test")
    val path = dir.resolve("knosh.json")

    testInit { global ->
        capturedGlobal = global
        InitResult.Success(path)
      }
      .test("")

    capturedGlobal shouldBe false
  }

  test("init --global calls executor with global=true") {
    var capturedGlobal: Boolean? = null
    val dir = Files.createTempDirectory("knosh-init-cli-test")
    val path = dir.resolve("knosh.json")

    testInit { global ->
        capturedGlobal = global
        InitResult.Success(path)
      }
      .test("--global")

    capturedGlobal shouldBe true
  }

  test("init prints written path on success") {
    val dir = Files.createTempDirectory("knosh-init-cli-test")
    val path = dir.resolve("knosh.json")

    val result = testInit { InitResult.Success(path) }.test("")

    result.output shouldContain path.toString()
  }

  test("init exits with code 0 on success") {
    val dir = Files.createTempDirectory("knosh-init-cli-test")
    val path = dir.resolve("knosh.json")

    val result = testInit { InitResult.Success(path) }.test("")

    result.statusCode shouldBe 0
  }

  test("init exits with non-zero code on failure") {
    val result = testInit { InitResult.Failure("Config file already exists: /foo") }.test("")

    result.statusCode shouldBe 1
  }

  test("init prints error message on failure") {
    val result = testInit { InitResult.Failure("Config file already exists: /foo/knosh.json") }.test("")

    result.output shouldContain "already exists"
  }

  test("init --global prints agents directory path on success") {
    val dir = Files.createTempDirectory("knosh-init-cli-test")
    val path = dir.resolve("knosh.json")
    val agentsDir = dir.resolve("agents")

    val result = testInit { InitResult.Success(path, agentsDir) }.test("--global")

    result.output shouldContain agentsDir.toString()
  }

  test("init without --global does not print agents directory") {
    val dir = Files.createTempDirectory("knosh-init-cli-test")
    val path = dir.resolve("knosh.json")

    val result = testInit { InitResult.Success(path, agentsDir = null) }.test("")

    result.output shouldNotContain "Agents directory"
  }

  test("init --global echoes commands directory path") {
    val result =
      Init { _ ->
          InitResult.Success(
            Path.of("/tmp/cfg"),
            agentsDir = Path.of("/tmp/agents"),
            commandsDir = Path.of("/tmp/commands"),
          )
        }
        .test("--global")

    result.output shouldContain "Commands directory created at /tmp/commands"
  }

  test("init without --global does not print commands directory") {
    val dir = Files.createTempDirectory("knosh-init-cli-test")
    val path = dir.resolve("knosh.json")

    val result = testInit { InitResult.Success(path, commandsDir = null) }.test("")

    result.output shouldNotContain "Commands directory"
  }
}
