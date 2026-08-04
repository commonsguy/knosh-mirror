package com.commonsware.knosh.agents

import de.infix.testBalloon.framework.core.testSuite
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import okio.Path.Companion.toPath
import okio.fakefilesystem.FakeFileSystem

val McpServerConfigTest by testSuite {
  test("missing mcp object yields an empty map") {
    val fs = FakeFileSystem()

    val config =
      loadKnoshConfig(
        globalConfigFile = "/mcp-test/missing.json".toPath(),
        localConfigFile = "/mcp-test/missing2.json".toPath(),
        fileSystem = fs,
      )

    config.mcp shouldBe emptyMap()
  }

  test("a valid command entry decodes with effectiveCommand equal to command") {
    val fs = FakeFileSystem()
    val file = "/mcp-test/command.json".toPath()
    val noLocal = "/mcp-test-no-local/.knosh.json".toPath()

    fs.createDirectories(file.parent!!)
    fs.write(file) { writeUtf8("""{"mcp": {"my-server": {"command": ["bun", "x", "my-mcp"]}}}""") }

    val config = loadKnoshConfig(globalConfigFile = file, localConfigFile = noLocal, fileSystem = fs)

    val server = config.mcp.getValue("my-server")
    server.effectiveCommand shouldBe listOf("bun", "x", "my-mcp")
  }

  test("a valid commandLine entry resolves effectiveCommand via tokenization") {
    val fs = FakeFileSystem()
    val file = "/mcp-test/commandline.json".toPath()
    val noLocal = "/mcp-test-no-local/.knosh.json".toPath()

    fs.createDirectories(file.parent!!)
    fs.write(file) { writeUtf8("""{"mcp": {"my-server": {"commandLine": "bun x my-mcp \"/a b/c\""}}}""") }

    val config = loadKnoshConfig(globalConfigFile = file, localConfigFile = noLocal, fileSystem = fs)

    val server = config.mcp.getValue("my-server")
    server.effectiveCommand shouldBe listOf("bun", "x", "my-mcp", "/a b/c")
  }

  test("type defaults to local when omitted") {
    val fs = FakeFileSystem()
    val file = "/mcp-test/type-default.json".toPath()
    val noLocal = "/mcp-test-no-local/.knosh.json".toPath()

    fs.createDirectories(file.parent!!)
    fs.write(file) { writeUtf8("""{"mcp": {"my-server": {"command": ["bun"]}}}""") }

    val config = loadKnoshConfig(globalConfigFile = file, localConfigFile = noLocal, fileSystem = fs)

    config.mcp.getValue("my-server").type shouldBe "local"
  }

  test("a non-local type throws KnoshConfigException") {
    val fs = FakeFileSystem()
    val file = "/mcp-test/bad-type.json".toPath()
    val noLocal = "/mcp-test-no-local/.knosh.json".toPath()

    fs.createDirectories(file.parent!!)
    fs.write(file) { writeUtf8("""{"mcp": {"my-server": {"type": "remote", "command": ["bun"]}}}""") }

    val ex =
      shouldThrow<KnoshConfigException> {
        loadKnoshConfig(globalConfigFile = file, localConfigFile = noLocal, fileSystem = fs)
      }

    ex.message shouldContain "type"
  }

  test("neither command nor commandLine throws KnoshConfigException") {
    val fs = FakeFileSystem()
    val file = "/mcp-test/neither.json".toPath()
    val noLocal = "/mcp-test-no-local/.knosh.json".toPath()

    fs.createDirectories(file.parent!!)
    fs.write(file) { writeUtf8("""{"mcp": {"my-server": {}}}""") }

    val ex =
      shouldThrow<KnoshConfigException> {
        loadKnoshConfig(globalConfigFile = file, localConfigFile = noLocal, fileSystem = fs)
      }

    ex.message shouldContain "command"
  }

  test("both command and commandLine throws KnoshConfigException") {
    val fs = FakeFileSystem()
    val file = "/mcp-test/both.json".toPath()
    val noLocal = "/mcp-test-no-local/.knosh.json".toPath()

    fs.createDirectories(file.parent!!)
    fs.write(file) { writeUtf8("""{"mcp": {"my-server": {"command": ["bun"], "commandLine": "bun"}}}""") }

    val ex =
      shouldThrow<KnoshConfigException> {
        loadKnoshConfig(globalConfigFile = file, localConfigFile = noLocal, fileSystem = fs)
      }

    ex.message shouldContain "not both"
  }

  test("an empty effective command throws KnoshConfigException") {
    val fs = FakeFileSystem()
    val file = "/mcp-test/empty-command.json".toPath()
    val noLocal = "/mcp-test-no-local/.knosh.json".toPath()

    fs.createDirectories(file.parent!!)
    fs.write(file) { writeUtf8("""{"mcp": {"my-server": {"command": []}}}""") }

    val ex =
      shouldThrow<KnoshConfigException> {
        loadKnoshConfig(globalConfigFile = file, localConfigFile = noLocal, fileSystem = fs)
      }

    ex.message shouldContain "empty"
  }

  test("an empty commandLine that tokenizes to zero tokens throws KnoshConfigException") {
    val fs = FakeFileSystem()
    val file = "/mcp-test/empty-commandline.json".toPath()
    val noLocal = "/mcp-test-no-local/.knosh.json".toPath()

    fs.createDirectories(file.parent!!)
    fs.write(file) { writeUtf8("""{"mcp": {"my-server": {"commandLine": "   "}}}""") }

    shouldThrow<KnoshConfigException> {
      loadKnoshConfig(globalConfigFile = file, localConfigFile = noLocal, fileSystem = fs)
    }
  }

  test("enabled defaults to true") {
    val fs = FakeFileSystem()
    val file = "/mcp-test/enabled-default.json".toPath()
    val noLocal = "/mcp-test-no-local/.knosh.json".toPath()

    fs.createDirectories(file.parent!!)
    fs.write(file) { writeUtf8("""{"mcp": {"my-server": {"command": ["bun"]}}}""") }

    val config = loadKnoshConfig(globalConfigFile = file, localConfigFile = noLocal, fileSystem = fs)

    config.mcp.getValue("my-server").enabled shouldBe true
  }

  test("environment and timeout are decoded when present") {
    val fs = FakeFileSystem()
    val file = "/mcp-test/env-timeout.json".toPath()
    val noLocal = "/mcp-test-no-local/.knosh.json".toPath()

    fs.createDirectories(file.parent!!)
    fs.write(file) {
      writeUtf8(
        """{"mcp": {"my-server": {"command": ["bun"], "environment": {"FOO": "bar"}, "timeout": 30, "enabled": false}}}"""
      )
    }

    val config = loadKnoshConfig(globalConfigFile = file, localConfigFile = noLocal, fileSystem = fs)
    val server = config.mcp.getValue("my-server")

    server.environment shouldBe mapOf("FOO" to "bar")
    server.timeout shouldBe 30
    server.enabled shouldBe false
  }

  test("required defaults to false") {
    val fs = FakeFileSystem()
    val file = "/mcp-test/required-default.json".toPath()
    val noLocal = "/mcp-test-no-local/.knosh.json".toPath()

    fs.createDirectories(file.parent!!)
    fs.write(file) { writeUtf8("""{"mcp": {"my-server": {"command": ["bun"]}}}""") }

    val config = loadKnoshConfig(globalConfigFile = file, localConfigFile = noLocal, fileSystem = fs)

    config.mcp.getValue("my-server").required shouldBe false
  }

  test("required can be explicitly set to true") {
    val fs = FakeFileSystem()
    val file = "/mcp-test/required-true.json".toPath()
    val noLocal = "/mcp-test-no-local/.knosh.json".toPath()

    fs.createDirectories(file.parent!!)
    fs.write(file) { writeUtf8("""{"mcp": {"my-server": {"command": ["bun"], "required": true}}}""") }

    val config = loadKnoshConfig(globalConfigFile = file, localConfigFile = noLocal, fileSystem = fs)

    config.mcp.getValue("my-server").required shouldBe true
  }
}
