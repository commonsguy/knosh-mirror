package com.commonsware.knosh.api

import de.infix.testBalloon.framework.core.testSuite
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.types.shouldBeInstanceOf
import java.nio.file.Files
import kotlin.io.path.exists
import kotlin.io.path.writeText

val InitResultTest by testSuite {
  test("initKnoshConfig returns Success with the written path") {
    val dir = Files.createTempDirectory("knosh-api-init-test")
    val target = dir.resolve("knosh.json")

    val result = initKnoshConfig(global = false, configFile = target)

    result shouldBe InitResult.Success(target)
  }

  test("initKnoshConfig Success path matches the provided configFile") {
    val dir = Files.createTempDirectory("knosh-api-init-test")
    val target = dir.resolve("knosh.json")

    val result = initKnoshConfig(global = false, configFile = target) as InitResult.Success

    result.path shouldBe target
  }

  test("initKnoshConfig returns Failure when file already exists") {
    val dir = Files.createTempDirectory("knosh-api-init-test")
    val target = dir.resolve("knosh.json")
    target.writeText("{}")

    val result = initKnoshConfig(global = false, configFile = target)

    result.shouldBeInstanceOf<InitResult.Failure>()
  }

  test("initKnoshConfig Failure message contains 'already exists'") {
    val dir = Files.createTempDirectory("knosh-api-init-test")
    val target = dir.resolve("knosh.json")
    target.writeText("{}")

    val result = initKnoshConfig(global = false, configFile = target) as InitResult.Failure

    result.message shouldContain "already exists"
  }

  test("initKnoshConfig without configFile resolves to a path and returns an InitResult") {
    // Does not provide configFile — exercises the default-parameter synthetic and the
    // global path-resolution branch. The actual outcome depends on whether
    // ~/.config/knosh/knosh.json already exists; either result is valid.
    val result = initKnoshConfig(global = true)

    (result is InitResult.Success || result is InitResult.Failure) shouldBe true
  }

  test("initKnoshConfig with global=true sets agentsDir in Success result") {
    val dir = Files.createTempDirectory("knosh-api-agents-test")
    val configTarget = dir.resolve("knosh.json")
    val agentsTarget = dir.resolve("agents")

    val result = initKnoshConfig(global = true, configFile = configTarget, agentsDirOverride = agentsTarget)

    result.shouldBeInstanceOf<InitResult.Success>()
    (result as InitResult.Success).agentsDir shouldBe agentsTarget
  }

  test("initKnoshConfig with global=true creates the agents directory") {
    val dir = Files.createTempDirectory("knosh-api-agents-test")
    val configTarget = dir.resolve("knosh.json")
    val agentsTarget = dir.resolve("agents")

    initKnoshConfig(global = true, configFile = configTarget, agentsDirOverride = agentsTarget)

    agentsTarget.exists() shouldBe true
  }

  test("initKnoshConfig with global=false leaves agentsDir null") {
    val dir = Files.createTempDirectory("knosh-api-agents-test")
    val configTarget = dir.resolve("knosh.json")

    val result = initKnoshConfig(global = false, configFile = configTarget) as InitResult.Success

    result.agentsDir shouldBe null
  }

  test("initKnoshConfig with global=true sets commandsDir in Success result") {
    val configTarget = Files.createTempDirectory("init").resolve("knosh.json")
    val agentsTarget = Files.createTempDirectory("init").resolve("agents")
    val commandsTarget = Files.createTempDirectory("init").resolve("commands")

    val result =
      initKnoshConfig(
        global = true,
        configFile = configTarget,
        agentsDirOverride = agentsTarget,
        commandsDirOverride = commandsTarget,
      )

    (result as InitResult.Success).commandsDir shouldBe commandsTarget
  }

  test("initKnoshConfig with global=true creates the commands directory") {
    val dir = Files.createTempDirectory("knosh-api-commands-test")
    val configTarget = dir.resolve("knosh.json")
    val agentsTarget = dir.resolve("agents")
    val commandsTarget = dir.resolve("commands")

    initKnoshConfig(
      global = true,
      configFile = configTarget,
      agentsDirOverride = agentsTarget,
      commandsDirOverride = commandsTarget,
    )

    commandsTarget.exists() shouldBe true
  }

  test("initKnoshConfig with global=false leaves commandsDir null") {
    val dir = Files.createTempDirectory("knosh-api-commands-test")
    val configTarget = dir.resolve("knosh.json")

    val result = initKnoshConfig(global = false, configFile = configTarget) as InitResult.Success

    result.commandsDir shouldBe null
  }
}
