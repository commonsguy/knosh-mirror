package com.commonsware.knosh.app.subcommands

import com.commonsware.knosh.api.InitResult
import com.github.ajalt.clikt.command.test
import de.infix.testBalloon.framework.core.testSuite
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import okio.Path.Companion.toPath

internal fun testInit(executor: (Boolean, Map<String, String>) -> InitResult): Init = Init(executor = executor)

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

    testInit { global, _ ->
        capturedGlobal = global
        InitResult.Success("/tmp/knosh.json".toPath())
      }
      .test("")

    capturedGlobal shouldBe false
  }

  test("init --global calls executor with global=true") {
    var capturedGlobal: Boolean? = null

    testInit { global, _ ->
        capturedGlobal = global
        InitResult.Success("/tmp/knosh.json".toPath())
      }
      .test("--global")

    capturedGlobal shouldBe true
  }

  test("init prints written path on success") {
    val path = "/tmp/knosh.json".toPath()

    val result = testInit { _, _ -> InitResult.Success(path) }.test("")

    result.output shouldContain path.toString()
  }

  test("init exits with code 0 on success") {
    val path = "/tmp/knosh.json".toPath()

    val result = testInit { _, _ -> InitResult.Success(path) }.test("")

    result.statusCode shouldBe 0
  }

  test("init exits with non-zero code on failure") {
    val result = testInit { _, _ -> InitResult.Failure("Config file already exists: /foo") }.test("")

    result.statusCode shouldBe 1
  }

  test("init prints error message on failure") {
    val result = testInit { _, _ -> InitResult.Failure("Config file already exists: /foo/knosh.json") }.test("")

    result.output shouldContain "already exists"
  }

  test("init --global prints agents directory path on success") {
    val path = "/tmp/knosh.json".toPath()
    val agentsDir = "/tmp/agents".toPath()

    val result = testInit { _, _ -> InitResult.Success(path, agentsDir) }.test("--global")

    result.output shouldContain agentsDir.toString()
  }

  test("init without --global does not print agents directory") {
    val path = "/tmp/knosh.json".toPath()

    val result = testInit { _, _ -> InitResult.Success(path, agentsDir = null) }.test("")

    result.output shouldNotContain "Agents directory"
  }

  test("init --global echoes commands directory path") {
    val result =
      Init { _, _ ->
          InitResult.Success(
            "/tmp/cfg".toPath(),
            agentsDir = "/tmp/agents".toPath(),
            commandsDir = "/tmp/commands".toPath(),
          )
        }
        .test("--global")

    result.output shouldContain "Commands directory created at /tmp/commands"
  }

  test("init without --global does not print commands directory") {
    val path = "/tmp/knosh.json".toPath()

    val result = testInit { _, _ -> InitResult.Success(path, commandsDir = null) }.test("")

    result.output shouldNotContain "Commands directory"
  }

  test("init --global echoes 'Config already exists' when configWritten is false") {
    val result = testInit { _, _ -> InitResult.Success("/tmp/cfg".toPath(), configWritten = false) }.test("--global")

    result.output shouldContain "Config already exists"
  }

  test("init --global echoes each copied command name") {
    val result =
      testInit { _, _ ->
          InitResult.Success("/tmp/cfg".toPath(), copiedCommands = listOf("/tmp/commands/review-plan.md".toPath()))
        }
        .test("--global")

    result.output shouldContain "review-plan.md"
  }

  test("init --global does not echo copied commands line when none were installed") {
    val result = testInit { _, _ -> InitResult.Success("/tmp/cfg".toPath()) }.test("--global")

    result.output shouldNotContain "Installed pre-packaged command"
  }

  test("init passes bundled commands map to executor") {
    var capturedCommands: Map<String, String>? = null

    testInit { _, commands ->
        capturedCommands = commands
        InitResult.Success("/tmp/cfg".toPath())
      }
      .test("")

    val commands = capturedCommands
    commands.shouldNotBeNull()
    commands.keys shouldContain "review-plan.md"
  }
}
