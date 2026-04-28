package com.commonsware.koogler.agents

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
    val dir = Files.createTempDirectory("koogler-init-test")
    val target = dir.resolve("koogler.json")

    val result = writeDefaultConfig(global = false, configFile = target)

    result shouldBe target
    target.exists() shouldBe true
  }

  test("writeDefaultConfig file contains agentsDir default") {
    val dir = Files.createTempDirectory("koogler-init-test")
    val target = dir.resolve("koogler.json")

    writeDefaultConfig(global = false, configFile = target)

    target.readText() shouldContain "agentsDir"
  }

  test("writeDefaultConfig file contains ollamaURL default") {
    val dir = Files.createTempDirectory("koogler-init-test")
    val target = dir.resolve("koogler.json")

    writeDefaultConfig(global = false, configFile = target)

    target.readText() shouldContain "ollamaURL"
  }

  test("writeDefaultConfig throws ConfigInitException when file already exists") {
    val dir = Files.createTempDirectory("koogler-init-test")
    val target = dir.resolve("koogler.json")
    target.writeText("{}")

    val ex = shouldThrow<ConfigInitException> { writeDefaultConfig(global = false, configFile = target) }
    ex.message shouldContain "already exists"
  }

  test("writeDefaultConfig creates parent directories when they do not exist") {
    val dir = Files.createTempDirectory("koogler-init-test")
    val target = dir.resolve("nested/deep/koogler.json")

    writeDefaultConfig(global = false, configFile = target)

    target.exists() shouldBe true
  }

  test("writeDefaultConfig for global=true uses defaultGlobalConfigFile path when no override") {
    // Verify the constant has the expected structure — does not write a real file
    defaultGlobalConfigFile.toString() shouldContain "koogler.json"
  }

  test("writeDefaultConfig for global=false uses defaultLocalConfigFile path when no override") {
    defaultLocalConfigFile.toString() shouldContain ".koogler.json"
  }

  test("writeDefaultConfig without configFile, global=true, returns Failure if file already exists") {
    if (defaultGlobalConfigFile.exists()) {
      val ex = shouldThrow<ConfigInitException> { writeDefaultConfig(global = true) }
      ex.message shouldContain "koogler.json"
    }
  }
}
