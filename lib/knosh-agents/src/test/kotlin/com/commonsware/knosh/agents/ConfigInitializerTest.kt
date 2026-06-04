package com.commonsware.knosh.agents

import de.infix.testBalloon.framework.core.testSuite
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import okio.fakefilesystem.FakeFileSystem

val ConfigInitializerTest by testSuite {
  test("writeDefaultConfig(global = false) writes to defaultLocalConfigFile by default") {
    val fs = FakeFileSystem()

    val result = writeDefaultConfig(global = false, fileSystem = fs)

    result shouldBe defaultLocalConfigFile
    fs.exists(defaultLocalConfigFile) shouldBe true
  }

  test("writeDefaultConfig(global = true) writes to defaultGlobalConfigFile by default") {
    val fs = FakeFileSystem()

    val result = writeDefaultConfig(global = true, fileSystem = fs)

    result shouldBe defaultGlobalConfigFile
    fs.exists(defaultGlobalConfigFile) shouldBe true
  }

  test("writeDefaultConfig file contains agentsDir default") {
    val fs = FakeFileSystem()

    writeDefaultConfig(global = false, fileSystem = fs)

    fs.read(defaultLocalConfigFile) { readUtf8() } shouldContain "agentsDir"
  }

  test("writeDefaultConfig file contains ollamaURL default") {
    val fs = FakeFileSystem()

    writeDefaultConfig(global = false, fileSystem = fs)

    fs.read(defaultLocalConfigFile) { readUtf8() } shouldContain "ollamaURL"
  }

  test("writeDefaultConfig throws ConfigInitException when file already exists") {
    val fs = FakeFileSystem()

    fs.createDirectories(defaultLocalConfigFile.parent!!)
    fs.write(defaultLocalConfigFile) { writeUtf8("{}") }

    val ex = shouldThrow<ConfigInitException> { writeDefaultConfig(global = false, fileSystem = fs) }

    ex.message shouldContain "already exists"
  }

  test("writeDefaultConfig creates parent directories when they do not exist") {
    val fs = FakeFileSystem()

    writeDefaultConfig(global = true, fileSystem = fs)

    fs.exists(defaultGlobalConfigFile) shouldBe true
  }

  test("createGlobalAgentsDir creates the directory when it does not exist") {
    val fs = FakeFileSystem()

    val result = createGlobalAgentsDir(fileSystem = fs)

    result shouldBe defaultGlobalAgentsDir
    fs.exists(defaultGlobalAgentsDir) shouldBe true
  }

  test("createGlobalAgentsDir is idempotent when directory already exists") {
    val fs = FakeFileSystem()

    fs.createDirectories(defaultGlobalAgentsDir)

    val result = createGlobalAgentsDir(fileSystem = fs)

    result shouldBe defaultGlobalAgentsDir
    fs.exists(defaultGlobalAgentsDir) shouldBe true
  }

  test("defaultGlobalAgentsDir path contains 'agents'") { defaultGlobalAgentsDir.toString() shouldContain "agents" }

  test("createGlobalCommandsDir creates the directory") {
    val fs = FakeFileSystem()

    val path = createGlobalCommandsDir(fileSystem = fs)

    path shouldBe defaultGlobalCommandsDir
    fs.exists(defaultGlobalCommandsDir) shouldBe true
  }

  test("createGlobalCommandsDir is idempotent when directory already exists") {
    val fs = FakeFileSystem()

    fs.createDirectories(defaultGlobalCommandsDir)

    val path = createGlobalCommandsDir(fileSystem = fs)

    path shouldBe defaultGlobalCommandsDir
    fs.exists(defaultGlobalCommandsDir) shouldBe true
  }

  test("defaultGlobalCommandsDir path contains 'commands'") {
    defaultGlobalCommandsDir.toString() shouldContain "commands"
  }
}
