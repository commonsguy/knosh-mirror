package com.commonsware.knosh.agents

import de.infix.testBalloon.framework.core.testSuite
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import java.nio.file.Files
import kotlin.io.path.writeText

val KnoshConfigTest by testSuite {
  val noLocalConfig = Files.createTempDirectory("knosh-no-local").resolve(".knosh.json")

  test("missing file returns all defaults") {
    val file = Files.createTempDirectory("knosh-config-test").resolve("nonexistent.json")

    val config = loadKnoshConfig(globalConfigFile = file, localConfigFile = noLocalConfig)

    config.ollamaURL shouldBe "http://localhost:11434"
    config.agentsDir shouldBe "~/.config/knosh/agents"
  }

  test("empty object returns all defaults") {
    val file = Files.createTempFile("knosh-config-test", ".json").also { it.writeText("{}") }

    val config = loadKnoshConfig(globalConfigFile = file, localConfigFile = noLocalConfig)

    config.ollamaURL shouldBe "http://localhost:11434"
    config.agentsDir shouldBe "~/.config/knosh/agents"
  }

  test("ollamaURL is read from file") {
    val file =
      Files.createTempFile("knosh-config-test", ".json").also {
        it.writeText("""{"ollamaURL": "http://192.168.1.100:11434"}""")
      }

    val config = loadKnoshConfig(globalConfigFile = file, localConfigFile = noLocalConfig)

    config.ollamaURL shouldBe "http://192.168.1.100:11434"
  }

  test("agentsDir is read from file") {
    val file =
      Files.createTempFile("knosh-config-test", ".json").also { it.writeText("""{"agentsDir": "/custom/agents"}""") }

    val config = loadKnoshConfig(globalConfigFile = file, localConfigFile = noLocalConfig)

    config.agentsDir shouldBe "/custom/agents"
  }

  test("both fields overridden") {
    val file =
      Files.createTempFile("knosh-config-test", ".json").also {
        it.writeText("""{"ollamaURL": "http://10.0.0.1:11434", "agentsDir": "/my/agents"}""")
      }

    val config = loadKnoshConfig(globalConfigFile = file, localConfigFile = noLocalConfig)

    config.ollamaURL shouldBe "http://10.0.0.1:11434"
    config.agentsDir shouldBe "/my/agents"
  }

  test("unknown keys are ignored") {
    val file =
      Files.createTempFile("knosh-config-test", ".json").also {
        it.writeText("""{"ollamaURL": "http://10.0.0.1:11434", "unknownKey": "value"}""")
      }

    val config = loadKnoshConfig(globalConfigFile = file, localConfigFile = noLocalConfig)

    config.ollamaURL shouldBe "http://10.0.0.1:11434"
  }

  test("invalid JSON throws KnoshConfigException") {
    val file = Files.createTempFile("knosh-config-test", ".json").also { it.writeText("not json {{{") }

    shouldThrow<KnoshConfigException> { loadKnoshConfig(globalConfigFile = file, localConfigFile = noLocalConfig) }
  }

  test("KnoshConfigException message identifies the file") {
    val file = Files.createTempFile("knosh-config-test", ".json").also { it.writeText("not json {{{") }

    shouldThrow<KnoshConfigException> { loadKnoshConfig(globalConfigFile = file, localConfigFile = noLocalConfig) }
      .message shouldContain file.toString()
  }

  test("API key fields default to null") {
    val file = Files.createTempFile("knosh-config-test", ".json").also { it.writeText("{}") }

    val config = loadKnoshConfig(globalConfigFile = file, localConfigFile = noLocalConfig)

    config.anthropicApiKey shouldBe null
    config.mistralApiKey shouldBe null
    config.openAiApiKey shouldBe null
  }

  test("anthropicApiKey is read from file") {
    val file =
      Files.createTempFile("knosh-config-test", ".json").also { it.writeText("""{"anthropicApiKey": "sk-ant-test"}""") }

    val config = loadKnoshConfig(globalConfigFile = file, localConfigFile = noLocalConfig)

    config.anthropicApiKey shouldBe "sk-ant-test"
  }

  test("mistralApiKey is read from file") {
    val file =
      Files.createTempFile("knosh-config-test", ".json").also { it.writeText("""{"mistralApiKey": "mk-test"}""") }

    val config = loadKnoshConfig(globalConfigFile = file, localConfigFile = noLocalConfig)

    config.mistralApiKey shouldBe "mk-test"
  }

  test("openAiApiKey is read from file") {
    val file =
      Files.createTempFile("knosh-config-test", ".json").also { it.writeText("""{"openAiApiKey": "sk-test"}""") }

    val config = loadKnoshConfig(globalConfigFile = file, localConfigFile = noLocalConfig)

    config.openAiApiKey shouldBe "sk-test"
  }

  test("local value overrides global value") {
    val globalFile =
      Files.createTempFile("knosh-config-global", ".json").also {
        it.writeText("""{"ollamaURL": "http://192.168.1.1:11434"}""")
      }
    val localFile =
      Files.createTempFile("knosh-config-local", ".json").also {
        it.writeText("""{"ollamaURL": "http://10.0.0.1:11434"}""")
      }

    val config = loadKnoshConfig(globalConfigFile = globalFile, localConfigFile = localFile)

    config.ollamaURL shouldBe "http://10.0.0.1:11434"
  }

  test("global value preserved when key absent from local") {
    val globalFile =
      Files.createTempFile("knosh-config-global", ".json").also {
        it.writeText("""{"ollamaURL": "http://192.168.1.1:11434"}""")
      }
    val localFile = Files.createTempFile("knosh-config-local", ".json").also { it.writeText("{}") }

    val config = loadKnoshConfig(globalConfigFile = globalFile, localConfigFile = localFile)

    config.ollamaURL shouldBe "http://192.168.1.1:11434"
  }

  test("local key absent from global uses local value") {
    val globalFile = Files.createTempFile("knosh-config-global", ".json").also { it.writeText("{}") }
    val localFile =
      Files.createTempFile("knosh-config-local", ".json").also {
        it.writeText("""{"ollamaURL": "http://10.0.0.1:11434"}""")
      }

    val config = loadKnoshConfig(globalConfigFile = globalFile, localConfigFile = localFile)

    config.ollamaURL shouldBe "http://10.0.0.1:11434"
  }

  test("malformed local file falls back to global") {
    val globalFile =
      Files.createTempFile("knosh-config-global", ".json").also {
        it.writeText("""{"ollamaURL": "http://192.168.1.1:11434"}""")
      }
    val localFile = Files.createTempFile("knosh-config-local", ".json").also { it.writeText("not json {{{") }

    val config = loadKnoshConfig(globalConfigFile = globalFile, localConfigFile = localFile)

    config.ollamaURL shouldBe "http://192.168.1.1:11434"
  }

  test("missing local file uses global only") {
    val globalFile =
      Files.createTempFile("knosh-config-global", ".json").also {
        it.writeText("""{"ollamaURL": "http://192.168.1.1:11434"}""")
      }
    val noLocal = Files.createTempDirectory("knosh-config-test").resolve(".knosh.json")

    val config = loadKnoshConfig(globalConfigFile = globalFile, localConfigFile = noLocal)

    config.ollamaURL shouldBe "http://192.168.1.1:11434"
  }

  test("global config path that is a directory throws KnoshConfigException") {
    val dir = Files.createTempDirectory("knosh-config-dir-test")

    shouldThrow<KnoshConfigException> { loadKnoshConfig(globalConfigFile = dir, localConfigFile = noLocalConfig) }
  }

  test("KnoshConfig default commandsDir is ~/.config/knosh/commands") {
    val config =
      loadKnoshConfig(
        globalConfigFile = Files.createTempDirectory("k").resolve("missing.json"),
        localConfigFile = Files.createTempDirectory("k").resolve("missing.json"),
      )

    config.commandsDir shouldBe "~/.config/knosh/commands"
  }

  test("KnoshConfig honors commandsDir override from JSON") {
    val dir = Files.createTempDirectory("k-cfg")
    val configFile = dir.resolve("knosh.json").also { it.writeText("""{"commandsDir": "/custom/commands"}""") }

    val config = loadKnoshConfig(globalConfigFile = configFile, localConfigFile = dir.resolve("missing.json"))

    config.commandsDir shouldBe "/custom/commands"
  }
}
