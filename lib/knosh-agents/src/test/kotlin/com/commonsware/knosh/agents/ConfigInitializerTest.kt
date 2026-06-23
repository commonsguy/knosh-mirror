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

  test("installPrepackagedCommands writes missing files to the commands directory") {
    val fs = FakeFileSystem()
    val dir = defaultGlobalCommandsDir

    fs.createDirectories(dir)

    val copied = installPrepackagedCommands(mapOf("review-plan.md" to "---\ndescription: test\n---\nHello"), dir, fs)

    copied.size shouldBe 1
    copied[0] shouldBe dir / "review-plan.md"
    fs.read(dir / "review-plan.md") { readUtf8() } shouldContain "Hello"
  }

  test("installPrepackagedCommands does not overwrite an existing file") {
    val fs = FakeFileSystem()
    val dir = defaultGlobalCommandsDir

    fs.createDirectories(dir)
    fs.write(dir / "review-plan.md") { writeUtf8("original") }

    val copied = installPrepackagedCommands(mapOf("review-plan.md" to "new content"), dir, fs)

    copied shouldBe emptyList()
    fs.read(dir / "review-plan.md") { readUtf8() } shouldBe "original"
  }

  test("installPrepackagedCommands returns empty list when commands map is empty") {
    val fs = FakeFileSystem()
    val dir = defaultGlobalCommandsDir

    fs.createDirectories(dir)

    val copied = installPrepackagedCommands(emptyMap(), dir, fs)

    copied shouldBe emptyList()
  }

  test("installPrepackagedCommands copies only the missing files when some already exist") {
    val fs = FakeFileSystem()
    val dir = defaultGlobalCommandsDir

    fs.createDirectories(dir)
    fs.write(dir / "existing.md") { writeUtf8("keep") }

    val copied = installPrepackagedCommands(mapOf("existing.md" to "new", "new.md" to "hello"), dir, fs)

    copied.size shouldBe 1
    copied[0] shouldBe dir / "new.md"
  }

  test("writeDefaultConfig(global = true) creates parent directories for global config") {
    val fs = FakeFileSystem()

    writeDefaultConfig(global = true, fileSystem = fs)

    fs.exists(defaultGlobalConfigFile.parent!!) shouldBe true
    fs.exists(defaultGlobalConfigFile) shouldBe true
  }

  test("installPrepackagedCommands throws ConfigInitException when a write fails") {
    val fs = FakeFileSystem()
    val dir = defaultGlobalCommandsDir

    fs.createDirectories(dir)

    val ex =
      shouldThrow<ConfigInitException> {
        installPrepackagedCommands(mapOf("missing-parent/foo.md" to "content"), dir, fs)
      }

    ex.message shouldContain "Failed to write bundled command"
  }
}
