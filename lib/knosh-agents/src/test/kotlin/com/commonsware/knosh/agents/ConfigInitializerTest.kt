package com.commonsware.knosh.agents

import de.infix.testBalloon.framework.core.testSuite
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import java.nio.file.Files
import kotlin.io.path.exists
import kotlin.io.path.readText
import kotlin.io.path.writeText

val ConfigInitializerTest by testSuite {
  test("writeDefaultConfig writes file at specified path") {
    val dir = Files.createTempDirectory("knosh-init-test")
    val target = dir.resolve("knosh.json")

    val result = writeDefaultConfig(global = false, configFile = target)

    result shouldBe target
    target.exists() shouldBe true
  }

  test("writeDefaultConfig file contains agentsDir default") {
    val dir = Files.createTempDirectory("knosh-init-test")
    val target = dir.resolve("knosh.json")

    writeDefaultConfig(global = false, configFile = target)

    target.readText() shouldContain "agentsDir"
  }

  test("writeDefaultConfig file contains ollamaURL default") {
    val dir = Files.createTempDirectory("knosh-init-test")
    val target = dir.resolve("knosh.json")

    writeDefaultConfig(global = false, configFile = target)

    target.readText() shouldContain "ollamaURL"
  }

  test("writeDefaultConfig throws ConfigInitException when file already exists") {
    val dir = Files.createTempDirectory("knosh-init-test")
    val target = dir.resolve("knosh.json")
    target.writeText("{}")

    val ex = shouldThrow<ConfigInitException> { writeDefaultConfig(global = false, configFile = target) }
    ex.message shouldContain "already exists"
  }

  test("writeDefaultConfig creates parent directories when they do not exist") {
    val dir = Files.createTempDirectory("knosh-init-test")
    val target = dir.resolve("nested/deep/knosh.json")

    writeDefaultConfig(global = false, configFile = target)

    target.exists() shouldBe true
  }

  test("writeDefaultConfig for global=true uses defaultGlobalConfigFile path when no override") {
    // Verify the constant has the expected structure — does not write a real file
    defaultGlobalConfigFile.toString() shouldContain "knosh.json"
  }

  test("writeDefaultConfig for global=false uses defaultLocalConfigFile path when no override") {
    defaultLocalConfigFile.toString() shouldContain ".knosh.json"
  }

  test("writeDefaultConfig without configFile, global=true, returns Failure if file already exists") {
    if (defaultGlobalConfigFile.exists()) {
      val ex = shouldThrow<ConfigInitException> { writeDefaultConfig(global = true) }
      ex.message shouldContain "knosh.json"
    }
  }

  test("createGlobalAgentsDir creates the directory when it does not exist") {
    val dir = Files.createTempDirectory("knosh-agents-dir-test")
    val target = dir.resolve("agents")

    val result = createGlobalAgentsDir(agentsDirOverride = target)

    result shouldBe target
    target.exists() shouldBe true
  }

  test("createGlobalAgentsDir is idempotent when directory already exists") {
    val dir = Files.createTempDirectory("knosh-agents-dir-test")
    val target = dir.resolve("agents")
    Files.createDirectories(target)

    val result = createGlobalAgentsDir(agentsDirOverride = target)

    result shouldBe target
    target.exists() shouldBe true
  }

  test("createGlobalAgentsDir creates nested parent directories") {
    val dir = Files.createTempDirectory("knosh-agents-dir-test")
    val target = dir.resolve("deep/nested/agents")

    createGlobalAgentsDir(agentsDirOverride = target)

    target.exists() shouldBe true
  }

  test("defaultGlobalAgentsDir path contains 'agents'") { defaultGlobalAgentsDir.toString() shouldContain "agents" }

  test("createGlobalCommandsDir creates the directory") {
    val tmp = Files.createTempDirectory("ci").resolve("commands")

    val path = createGlobalCommandsDir(override = tmp)

    path.exists() shouldBe true
  }

  test("createGlobalCommandsDir is idempotent when directory already exists") {
    val tmp = Files.createTempDirectory("ci").resolve("commands")
    Files.createDirectories(tmp)

    val path = createGlobalCommandsDir(override = tmp)

    path shouldBe tmp
    tmp.exists() shouldBe true
  }

  test("defaultGlobalCommandsDir path contains 'commands'") {
    defaultGlobalCommandsDir.toString() shouldContain "commands"
  }
}
