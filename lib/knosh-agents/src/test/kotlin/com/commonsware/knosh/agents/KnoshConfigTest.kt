package com.commonsware.knosh.agents

import de.infix.testBalloon.framework.core.testSuite
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.maps.shouldHaveSize as shouldHaveMapSize
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import java.nio.file.attribute.PosixFilePermission
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okio.Path.Companion.toPath
import okio.fakefilesystem.FakeFileSystem

val KnoshConfigTest by testSuite {
  test("missing file returns all defaults") {
    val fs = FakeFileSystem()
    val file = "/knosh-config-test/nonexistent.json".toPath()
    val noLocalConfig = "/knosh-no-local/.knosh.json".toPath()

    val config = loadKnoshConfig(globalConfigFile = file, localConfigFile = noLocalConfig, fileSystem = fs)

    config.ollamaURL shouldBe "http://localhost:11434"
    config.agentsDir shouldBe "~/.config/knosh/agents"
  }

  test("empty object returns all defaults") {
    val fs = FakeFileSystem()
    val file = "/knosh-config-test/empty.json".toPath()
    val noLocalConfig = "/knosh-no-local/.knosh.json".toPath()

    fs.createDirectories(file.parent!!)
    fs.write(file) { writeUtf8("{}") }

    val config = loadKnoshConfig(globalConfigFile = file, localConfigFile = noLocalConfig, fileSystem = fs)

    config.ollamaURL shouldBe "http://localhost:11434"
    config.agentsDir shouldBe "~/.config/knosh/agents"
  }

  test("ollamaURL is read from file") {
    val fs = FakeFileSystem()
    val file = "/knosh-config-test/ollama.json".toPath()
    val noLocalConfig = "/knosh-no-local/.knosh.json".toPath()

    fs.createDirectories(file.parent!!)
    fs.write(file) { writeUtf8("""{"ollamaURL": "http://192.168.1.100:11434"}""") }

    val config = loadKnoshConfig(globalConfigFile = file, localConfigFile = noLocalConfig, fileSystem = fs)

    config.ollamaURL shouldBe "http://192.168.1.100:11434"
  }

  test("agentsDir is read from file") {
    val fs = FakeFileSystem()
    val file = "/knosh-config-test/agents.json".toPath()
    val noLocalConfig = "/knosh-no-local/.knosh.json".toPath()

    fs.createDirectories(file.parent!!)
    fs.write(file) { writeUtf8("""{"agentsDir": "/custom/agents"}""") }

    val config = loadKnoshConfig(globalConfigFile = file, localConfigFile = noLocalConfig, fileSystem = fs)

    config.agentsDir shouldBe "/custom/agents"
  }

  test("both fields overridden") {
    val fs = FakeFileSystem()
    val file = "/knosh-config-test/both.json".toPath()
    val noLocalConfig = "/knosh-no-local/.knosh.json".toPath()

    fs.createDirectories(file.parent!!)
    fs.write(file) { writeUtf8("""{"ollamaURL": "http://10.0.0.1:11434", "agentsDir": "/my/agents"}""") }

    val config = loadKnoshConfig(globalConfigFile = file, localConfigFile = noLocalConfig, fileSystem = fs)

    config.ollamaURL shouldBe "http://10.0.0.1:11434"
    config.agentsDir shouldBe "/my/agents"
  }

  test("unknown keys are ignored") {
    val fs = FakeFileSystem()
    val file = "/knosh-config-test/unknown.json".toPath()
    val noLocalConfig = "/knosh-no-local/.knosh.json".toPath()

    fs.createDirectories(file.parent!!)
    fs.write(file) { writeUtf8("""{"ollamaURL": "http://10.0.0.1:11434", "unknownKey": "value"}""") }

    val config = loadKnoshConfig(globalConfigFile = file, localConfigFile = noLocalConfig, fileSystem = fs)

    config.ollamaURL shouldBe "http://10.0.0.1:11434"
  }

  test("invalid JSON throws KnoshConfigException") {
    val fs = FakeFileSystem()
    val file = "/knosh-config-test/invalid.json".toPath()
    val noLocalConfig = "/knosh-no-local/.knosh.json".toPath()

    fs.createDirectories(file.parent!!)
    fs.write(file) { writeUtf8("not json {{{") }

    shouldThrow<KnoshConfigException> {
      loadKnoshConfig(globalConfigFile = file, localConfigFile = noLocalConfig, fileSystem = fs)
    }
  }

  test("KnoshConfigException message identifies the file") {
    val fs = FakeFileSystem()
    val file = "/knosh-config-test/invalid2.json".toPath()
    val noLocalConfig = "/knosh-no-local/.knosh.json".toPath()

    fs.createDirectories(file.parent!!)
    fs.write(file) { writeUtf8("not json {{{") }

    shouldThrow<KnoshConfigException> {
        loadKnoshConfig(globalConfigFile = file, localConfigFile = noLocalConfig, fileSystem = fs)
      }
      .message shouldContain file.toString()
  }

  test("API key fields default to null") {
    val fs = FakeFileSystem()
    val file = "/knosh-config-test/apikeys.json".toPath()
    val noLocalConfig = "/knosh-no-local/.knosh.json".toPath()

    fs.createDirectories(file.parent!!)
    fs.write(file) { writeUtf8("{}") }

    val config = loadKnoshConfig(globalConfigFile = file, localConfigFile = noLocalConfig, fileSystem = fs)

    config.anthropicApiKey shouldBe null
    config.mistralApiKey shouldBe null
    config.openAiApiKey shouldBe null
  }

  test("anthropicApiKey is read from file") {
    val fs = FakeFileSystem()
    val file = "/knosh-config-test/anthropic.json".toPath()
    val noLocalConfig = "/knosh-no-local/.knosh.json".toPath()

    fs.createDirectories(file.parent!!)
    fs.write(file) { writeUtf8("""{"anthropicApiKey": "sk-ant-test"}""") }

    val config = loadKnoshConfig(globalConfigFile = file, localConfigFile = noLocalConfig, fileSystem = fs)

    config.anthropicApiKey shouldBe "sk-ant-test"
  }

  test("mistralApiKey is read from file") {
    val fs = FakeFileSystem()
    val file = "/knosh-config-test/mistral.json".toPath()
    val noLocalConfig = "/knosh-no-local/.knosh.json".toPath()

    fs.createDirectories(file.parent!!)
    fs.write(file) { writeUtf8("""{"mistralApiKey": "mk-test"}""") }

    val config = loadKnoshConfig(globalConfigFile = file, localConfigFile = noLocalConfig, fileSystem = fs)

    config.mistralApiKey shouldBe "mk-test"
  }

  test("openAiApiKey is read from file") {
    val fs = FakeFileSystem()
    val file = "/knosh-config-test/openai.json".toPath()
    val noLocalConfig = "/knosh-no-local/.knosh.json".toPath()

    fs.createDirectories(file.parent!!)
    fs.write(file) { writeUtf8("""{"openAiApiKey": "sk-test"}""") }

    val config = loadKnoshConfig(globalConfigFile = file, localConfigFile = noLocalConfig, fileSystem = fs)

    config.openAiApiKey shouldBe "sk-test"
  }

  test("local value overrides global value") {
    val fs = FakeFileSystem()
    val globalFile = "/knosh-config-test/global.json".toPath()
    val localFile = "/knosh-config-test/local.json".toPath()

    fs.createDirectories(globalFile.parent!!)
    fs.write(globalFile) { writeUtf8("""{"ollamaURL": "http://192.168.1.1:11434"}""") }
    fs.write(localFile) { writeUtf8("""{"ollamaURL": "http://10.0.0.1:11434"}""") }

    val config = loadKnoshConfig(globalConfigFile = globalFile, localConfigFile = localFile, fileSystem = fs)

    config.ollamaURL shouldBe "http://10.0.0.1:11434"
  }

  test("global value preserved when key absent from local") {
    val fs = FakeFileSystem()
    val globalFile = "/knosh-config-test/global2.json".toPath()
    val localFile = "/knosh-config-test/local2.json".toPath()

    fs.createDirectories(globalFile.parent!!)
    fs.write(globalFile) { writeUtf8("""{"ollamaURL": "http://192.168.1.1:11434"}""") }
    fs.write(localFile) { writeUtf8("{}") }

    val config = loadKnoshConfig(globalConfigFile = globalFile, localConfigFile = localFile, fileSystem = fs)

    config.ollamaURL shouldBe "http://192.168.1.1:11434"
  }

  test("local key absent from global uses local value") {
    val fs = FakeFileSystem()
    val globalFile = "/knosh-config-test/global3.json".toPath()
    val localFile = "/knosh-config-test/local3.json".toPath()

    fs.createDirectories(globalFile.parent!!)
    fs.write(globalFile) { writeUtf8("{}") }
    fs.write(localFile) { writeUtf8("""{"ollamaURL": "http://10.0.0.1:11434"}""") }

    val config = loadKnoshConfig(globalConfigFile = globalFile, localConfigFile = localFile, fileSystem = fs)

    config.ollamaURL shouldBe "http://10.0.0.1:11434"
  }

  test("malformed local file falls back to global") {
    val fs = FakeFileSystem()
    val globalFile = "/knosh-config-test/global4.json".toPath()
    val localFile = "/knosh-config-test/local4.json".toPath()

    fs.createDirectories(globalFile.parent!!)
    fs.write(globalFile) { writeUtf8("""{"ollamaURL": "http://192.168.1.1:11434"}""") }
    fs.write(localFile) { writeUtf8("not json {{{") }

    val config = loadKnoshConfig(globalConfigFile = globalFile, localConfigFile = localFile, fileSystem = fs)

    config.ollamaURL shouldBe "http://192.168.1.1:11434"
  }

  test("missing local file uses global only") {
    val fs = FakeFileSystem()
    val globalFile = "/knosh-config-test/global5.json".toPath()
    val noLocal = "/knosh-config-test/missing.json".toPath()

    fs.createDirectories(globalFile.parent!!)
    fs.write(globalFile) { writeUtf8("""{"ollamaURL": "http://192.168.1.1:11434"}""") }

    val config = loadKnoshConfig(globalConfigFile = globalFile, localConfigFile = noLocal, fileSystem = fs)

    config.ollamaURL shouldBe "http://192.168.1.1:11434"
  }

  test("global config path that is a directory throws KnoshConfigException") {
    val fs = FakeFileSystem()
    val dir = "/knosh-config-dir-test".toPath()
    val noLocal = "/knosh-no-local/.knosh.json".toPath()

    fs.createDirectories(dir)

    shouldThrow<KnoshConfigException> {
      loadKnoshConfig(globalConfigFile = dir, localConfigFile = noLocal, fileSystem = fs)
    }
  }

  test("KnoshConfig default commandsDir is ~/.config/knosh/commands") {
    val fs = FakeFileSystem()
    val config =
      loadKnoshConfig(
        globalConfigFile = "/k/missing.json".toPath(),
        localConfigFile = "/k/missing2.json".toPath(),
        fileSystem = fs,
      )

    config.commandsDir shouldBe "~/.config/knosh/commands"
  }

  test("KnoshConfig honors commandsDir override from JSON") {
    val fs = FakeFileSystem()
    val globalFile = "/k-cfg/knosh.json".toPath()

    fs.createDirectories(globalFile.parent!!)
    fs.write(globalFile) { writeUtf8("""{"commandsDir": "/custom/commands"}""") }

    val config =
      loadKnoshConfig(globalConfigFile = globalFile, localConfigFile = "/k-cfg/missing.json".toPath(), fileSystem = fs)

    config.commandsDir shouldBe "/custom/commands"
  }

  test("defaultAgentId defaults to null") {
    val fs = FakeFileSystem()

    val config =
      loadKnoshConfig(
        globalConfigFile = "/k/missing.json".toPath(),
        localConfigFile = "/k/missing2.json".toPath(),
        fileSystem = fs,
      )

    config.defaultAgentId shouldBe null
  }

  test("defaultAgentId is read from file") {
    val fs = FakeFileSystem()
    val file = "/knosh-config-test/default-agent.json".toPath()
    val noLocalConfig = "/knosh-no-local/.knosh.json".toPath()

    fs.createDirectories(file.parent!!)
    fs.write(file) { writeUtf8("""{"defaultAgentId": "my-agent"}""") }

    val config = loadKnoshConfig(globalConfigFile = file, localConfigFile = noLocalConfig, fileSystem = fs)

    config.defaultAgentId shouldBe "my-agent"
  }

  test("KnoshConfig serializes non-null optional fields") {
    val config =
      KnoshConfig(
        anthropicApiKey = "sk-ant",
        defaultAgentId = "code-reviewer",
        mistralApiKey = "sk-mis",
        openAiApiKey = "sk-oai",
      )

    val serialized = Json.encodeToString(config)

    serialized shouldContain "sk-ant"
    serialized shouldContain "code-reviewer"
    serialized shouldContain "sk-mis"
    serialized shouldContain "sk-oai"
  }

  test("KnoshConfig reads all seven fields from JSON") {
    val fs = FakeFileSystem()
    val dir = "/knosh-all-fields".toPath()
    val noLocalConfig = "/knosh-no-local/.knosh.json".toPath()

    fs.createDirectories(dir)
    fs.write(dir / "knosh.json") {
      writeUtf8(
        """
        {
          "agentsDir": "/custom/agents",
          "anthropicApiKey": "sk-ant",
          "commandsDir": "/custom/cmds",
          "defaultAgentId": "my-agent",
          "mistralApiKey": "sk-mis",
          "ollamaURL": "http://example.com",
          "openAiApiKey": "sk-oai"
        }
        """
          .trimIndent()
      )
    }

    val config =
      loadKnoshConfig(globalConfigFile = dir / "knosh.json", localConfigFile = noLocalConfig, fileSystem = fs)

    config.agentsDir shouldBe "/custom/agents"
    config.anthropicApiKey shouldBe "sk-ant"
    config.commandsDir shouldBe "/custom/cmds"
    config.defaultAgentId shouldBe "my-agent"
    config.mistralApiKey shouldBe "sk-mis"
    config.ollamaURL shouldBe "http://example.com"
    config.openAiApiKey shouldBe "sk-oai"
  }

  test("world-writable global config file emits a warning via the injected seams") {
    val fs = FakeFileSystem()
    val file = "/knosh-config-test/knosh.json".toPath()
    val noLocalConfig = "/knosh-no-local/.knosh.json".toPath()
    val warnings = mutableListOf<String>()
    val permissions: (okio.Path) -> Set<PosixFilePermission>? = { path ->
      if (path == file) setOf(PosixFilePermission.OTHERS_WRITE) else null
    }

    loadKnoshConfig(
      globalConfigFile = file,
      localConfigFile = noLocalConfig,
      fileSystem = fs,
      permissions = permissions,
      warn = warnings::add,
    )

    warnings shouldHaveSize 1
    warnings[0] shouldContain file.toString()
  }

  test("disjoint mcp servers from global and local files are both present") {
    val fs = FakeFileSystem()
    val globalFile = "/knosh-config-test/global-mcp.json".toPath()
    val localFile = "/knosh-config-test/local-mcp.json".toPath()

    fs.createDirectories(globalFile.parent!!)
    fs.write(globalFile) { writeUtf8("""{"mcp": {"bar": {"commandLine": "bar-cmd"}}}""") }
    fs.write(localFile) { writeUtf8("""{"mcp": {"foo": {"commandLine": "foo-cmd"}}}""") }

    val config = loadKnoshConfig(globalConfigFile = globalFile, localConfigFile = localFile, fileSystem = fs)

    config.mcp shouldHaveMapSize 2
    config.mcp.keys shouldContain "bar"
    config.mcp.keys shouldContain "foo"
  }

  test("enabled-only local override keeps the global server's command and disables it") {
    val fs = FakeFileSystem()
    val globalFile = "/knosh-config-test/global-mcp2.json".toPath()
    val localFile = "/knosh-config-test/local-mcp2.json".toPath()

    fs.createDirectories(globalFile.parent!!)
    fs.write(globalFile) { writeUtf8("""{"mcp": {"bar": {"commandLine": "bar-cmd"}}}""") }
    fs.write(localFile) { writeUtf8("""{"mcp": {"bar": {"enabled": false}}}""") }

    val config = loadKnoshConfig(globalConfigFile = globalFile, localConfigFile = localFile, fileSystem = fs)

    config.mcp.getValue("bar").effectiveCommand shouldBe listOf("bar-cmd")
    config.mcp.getValue("bar").enabled shouldBe false
  }

  test("local toolLimits overrides only the field it names") {
    val fs = FakeFileSystem()
    val globalFile = "/knosh-config-test/global-limits.json".toPath()
    val localFile = "/knosh-config-test/local-limits.json".toPath()

    fs.createDirectories(globalFile.parent!!)
    fs.write(globalFile) { writeUtf8("""{"toolLimits": {"grepMaxMatches": 50}}""") }
    fs.write(localFile) { writeUtf8("""{"toolLimits": {"globMaxFiles": 10}}""") }

    val config = loadKnoshConfig(globalConfigFile = globalFile, localConfigFile = localFile, fileSystem = fs)

    config.toolLimits.grepMaxMatches shouldBe 50
    config.toolLimits.globMaxFiles shouldBe 10
  }

  test("local entry naming enabled plus another field over a global entry throws KnoshConfigException") {
    val fs = FakeFileSystem()
    val globalFile = "/knosh-config-test/global-mcp3.json".toPath()
    val localFile = "/knosh-config-test/local-mcp3.json".toPath()

    fs.createDirectories(globalFile.parent!!)
    fs.write(globalFile) { writeUtf8("""{"mcp": {"bar": {"commandLine": "bar-cmd"}}}""") }
    fs.write(localFile) { writeUtf8("""{"mcp": {"bar": {"enabled": false, "timeout": 5}}}""") }

    shouldThrow<KnoshConfigException> {
      loadKnoshConfig(globalConfigFile = globalFile, localConfigFile = localFile, fileSystem = fs)
    }
  }

  test("typo'd enabled-only local handle throws KnoshConfigException naming the handle") {
    val fs = FakeFileSystem()
    val globalFile = "/knosh-config-test/global-mcp4.json".toPath()
    val localFile = "/knosh-config-test/local-mcp4.json".toPath()

    fs.createDirectories(globalFile.parent!!)
    fs.write(globalFile) { writeUtf8("""{"mcp": {"bar": {"commandLine": "bar-cmd"}}}""") }
    fs.write(localFile) { writeUtf8("""{"mcp": {"barr": {"enabled": false}}}""") }

    shouldThrow<KnoshConfigException> {
        loadKnoshConfig(globalConfigFile = globalFile, localConfigFile = localFile, fileSystem = fs)
      }
      .message
      .orEmpty() shouldContain "barr"
  }
}
