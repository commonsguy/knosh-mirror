package com.commonsware.koogler.agents

import de.infix.testBalloon.framework.core.testSuite
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import java.nio.file.Files
import kotlin.io.path.writeText

val KooglerConfigTest by testSuite {
  test("missing file returns all defaults") {
    val file = Files.createTempDirectory("koogler-config-test").resolve("nonexistent.json")

    val config = loadKooglerConfig(file)

    config.ollamaURL shouldBe "http://localhost:11434"
    config.agentsDir shouldBe "~/.config/koogler/agents"
  }

  test("empty object returns all defaults") {
    val file = Files.createTempFile("koogler-config-test", ".json").also { it.writeText("{}") }

    val config = loadKooglerConfig(file)

    config.ollamaURL shouldBe "http://localhost:11434"
    config.agentsDir shouldBe "~/.config/koogler/agents"
  }

  test("ollamaURL is read from file") {
    val file =
      Files.createTempFile("koogler-config-test", ".json").also {
        it.writeText("""{"ollamaURL": "http://192.168.1.100:11434"}""")
      }

    val config = loadKooglerConfig(file)

    config.ollamaURL shouldBe "http://192.168.1.100:11434"
  }

  test("agentsDir is read from file") {
    val file =
      Files.createTempFile("koogler-config-test", ".json").also { it.writeText("""{"agentsDir": "/custom/agents"}""") }

    val config = loadKooglerConfig(file)

    config.agentsDir shouldBe "/custom/agents"
  }

  test("both fields overridden") {
    val file =
      Files.createTempFile("koogler-config-test", ".json").also {
        it.writeText("""{"ollamaURL": "http://10.0.0.1:11434", "agentsDir": "/my/agents"}""")
      }

    val config = loadKooglerConfig(file)

    config.ollamaURL shouldBe "http://10.0.0.1:11434"
    config.agentsDir shouldBe "/my/agents"
  }

  test("unknown keys are ignored") {
    val file =
      Files.createTempFile("koogler-config-test", ".json").also {
        it.writeText("""{"ollamaURL": "http://10.0.0.1:11434", "unknownKey": "value"}""")
      }

    val config = loadKooglerConfig(file)

    config.ollamaURL shouldBe "http://10.0.0.1:11434"
  }

  test("invalid JSON throws KooglerConfigException") {
    val file = Files.createTempFile("koogler-config-test", ".json").also { it.writeText("not json {{{") }

    shouldThrow<KooglerConfigException> { loadKooglerConfig(file) }
  }

  test("KooglerConfigException message identifies the file") {
    val file = Files.createTempFile("koogler-config-test", ".json").also { it.writeText("not json {{{") }

    shouldThrow<KooglerConfigException> { loadKooglerConfig(file) }.message shouldContain file.toString()
  }

  test("API key fields default to null") {
    val file = Files.createTempFile("koogler-config-test", ".json").also { it.writeText("{}") }

    val config = loadKooglerConfig(file)

    config.anthropicApiKey shouldBe null
    config.mistralApiKey shouldBe null
    config.openAiApiKey shouldBe null
  }

  test("anthropicApiKey is read from file") {
    val file =
      Files.createTempFile("koogler-config-test", ".json").also {
        it.writeText("""{"anthropicApiKey": "sk-ant-test"}""")
      }

    val config = loadKooglerConfig(file)

    config.anthropicApiKey shouldBe "sk-ant-test"
  }

  test("mistralApiKey is read from file") {
    val file =
      Files.createTempFile("koogler-config-test", ".json").also { it.writeText("""{"mistralApiKey": "mk-test"}""") }

    val config = loadKooglerConfig(file)

    config.mistralApiKey shouldBe "mk-test"
  }

  test("openAiApiKey is read from file") {
    val file =
      Files.createTempFile("koogler-config-test", ".json").also { it.writeText("""{"openAiApiKey": "sk-test"}""") }

    val config = loadKooglerConfig(file)

    config.openAiApiKey shouldBe "sk-test"
  }
}
