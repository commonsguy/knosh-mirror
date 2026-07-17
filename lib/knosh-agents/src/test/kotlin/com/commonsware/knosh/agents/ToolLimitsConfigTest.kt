package com.commonsware.knosh.agents

import com.commonsware.knosh.common.RuntimeContext
import de.infix.testBalloon.framework.core.testSuite
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import okio.Path.Companion.toPath
import okio.fakefilesystem.FakeFileSystem

val ToolLimitsConfigTest by testSuite {
  test("missing toolLimits yields default limits") {
    val fs = FakeFileSystem()
    val file = "/tl/nonexistent.json".toPath()
    val noLocal = "/tl-no-local/.knosh.json".toPath()

    val config = loadKnoshConfig(globalConfigFile = file, localConfigFile = noLocal, fileSystem = fs)

    config.toolLimits.globMaxFiles shouldBe 100
    config.toolLimits.grepMaxMatches shouldBe 100
    config.toolLimits.textReadMaxBytes shouldBe 51200
    config.toolLimits.webFetchMaxBytes shouldBe 131072
    config.toolLimits.grepMaxLineLength shouldBe 100000
    config.toolLimits.grepTimeoutMillis shouldBe 5000
  }

  test("a partial toolLimits object overrides one field and defaults the rest") {
    val fs = FakeFileSystem()
    val file = "/tl/partial.json".toPath()
    val noLocal = "/tl-no-local/.knosh.json".toPath()

    fs.createDirectories(file.parent!!)
    fs.write(file) { writeUtf8("""{"toolLimits":{"webFetchMaxBytes":262144}}""") }

    val config = loadKnoshConfig(globalConfigFile = file, localConfigFile = noLocal, fileSystem = fs)

    config.toolLimits.webFetchMaxBytes shouldBe 262144
    config.toolLimits.globMaxFiles shouldBe 100
  }

  test("a non-positive limit throws KnoshConfigException") {
    val fs = FakeFileSystem()
    val file = "/tl/invalid.json".toPath()
    val noLocal = "/tl-no-local/.knosh.json".toPath()

    fs.createDirectories(file.parent!!)
    fs.write(file) { writeUtf8("""{"toolLimits":{"globMaxFiles":0}}""") }

    val ex =
      shouldThrow<KnoshConfigException> {
        loadKnoshConfig(globalConfigFile = file, localConfigFile = noLocal, fileSystem = fs)
      }

    ex.message shouldContain "globMaxFiles"
  }

  test("a non-positive grepMaxMatches throws KnoshConfigException") {
    val fs = FakeFileSystem()
    val file = "/tl/invalid-grep.json".toPath()
    val noLocal = "/tl-no-local/.knosh.json".toPath()

    fs.createDirectories(file.parent!!)
    fs.write(file) { writeUtf8("""{"toolLimits":{"grepMaxMatches":0}}""") }

    val ex =
      shouldThrow<KnoshConfigException> {
        loadKnoshConfig(globalConfigFile = file, localConfigFile = noLocal, fileSystem = fs)
      }

    ex.message shouldContain "grepMaxMatches"
  }

  test("a non-positive textReadMaxBytes throws KnoshConfigException") {
    val fs = FakeFileSystem()
    val file = "/tl/invalid-text.json".toPath()
    val noLocal = "/tl-no-local/.knosh.json".toPath()

    fs.createDirectories(file.parent!!)
    fs.write(file) { writeUtf8("""{"toolLimits":{"textReadMaxBytes":0}}""") }

    val ex =
      shouldThrow<KnoshConfigException> {
        loadKnoshConfig(globalConfigFile = file, localConfigFile = noLocal, fileSystem = fs)
      }

    ex.message shouldContain "textReadMaxBytes"
  }

  test("a non-positive webFetchMaxBytes throws KnoshConfigException") {
    val fs = FakeFileSystem()
    val file = "/tl/invalid-web.json".toPath()
    val noLocal = "/tl-no-local/.knosh.json".toPath()

    fs.createDirectories(file.parent!!)
    fs.write(file) { writeUtf8("""{"toolLimits":{"webFetchMaxBytes":0}}""") }

    val ex =
      shouldThrow<KnoshConfigException> {
        loadKnoshConfig(globalConfigFile = file, localConfigFile = noLocal, fileSystem = fs)
      }

    ex.message shouldContain "webFetchMaxBytes"
  }

  test("a non-positive grepMaxLineLength throws KnoshConfigException") {
    val fs = FakeFileSystem()
    val file = "/tl/invalid-grep-line.json".toPath()
    val noLocal = "/tl-no-local/.knosh.json".toPath()

    fs.createDirectories(file.parent!!)
    fs.write(file) { writeUtf8("""{"toolLimits":{"grepMaxLineLength":0}}""") }

    val ex =
      shouldThrow<KnoshConfigException> {
        loadKnoshConfig(globalConfigFile = file, localConfigFile = noLocal, fileSystem = fs)
      }

    ex.message shouldContain "grepMaxLineLength"
  }

  test("a non-positive grepTimeoutMillis throws KnoshConfigException") {
    val fs = FakeFileSystem()
    val file = "/tl/invalid-grep-timeout.json".toPath()
    val noLocal = "/tl-no-local/.knosh.json".toPath()

    fs.createDirectories(file.parent!!)
    fs.write(file) { writeUtf8("""{"toolLimits":{"grepTimeoutMillis":0}}""") }

    val ex =
      shouldThrow<KnoshConfigException> {
        loadKnoshConfig(globalConfigFile = file, localConfigFile = noLocal, fileSystem = fs)
      }

    ex.message shouldContain "grepTimeoutMillis"
  }

  test("writeDefaultConfig includes the toolLimits defaults") {
    val fs = FakeFileSystem()
    val ctx = RuntimeContext(fileSystem = fs)

    writeDefaultConfig(global = false, context = ctx)

    val text = fs.read(defaultLocalConfigFile(ctx)) { readUtf8() }

    text shouldContain "toolLimits"
    text shouldContain "webFetchMaxBytes"
  }
}
