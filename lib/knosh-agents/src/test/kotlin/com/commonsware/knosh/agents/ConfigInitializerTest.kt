package com.commonsware.knosh.agents

import com.commonsware.knosh.common.RuntimeContext
import de.infix.testBalloon.framework.core.testSuite
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import okio.fakefilesystem.FakeFileSystem

val ConfigInitializerTest by testSuite {
  test("writeDefaultConfig(global = false) writes to defaultLocalConfigFile by default") {
    val fs = FakeFileSystem()
    val ctx = RuntimeContext(fileSystem = fs)

    val result = writeDefaultConfig(global = false, context = ctx)

    result shouldBe defaultLocalConfigFile(ctx)
    fs.exists(defaultLocalConfigFile(ctx)) shouldBe true
  }

  test("writeDefaultConfig(global = true) writes to defaultGlobalConfigFile by default") {
    val fs = FakeFileSystem()
    val ctx = RuntimeContext(fileSystem = fs)

    val result = writeDefaultConfig(global = true, context = ctx)

    result shouldBe defaultGlobalConfigFile(ctx)
    fs.exists(defaultGlobalConfigFile(ctx)) shouldBe true
  }

  test("writeDefaultConfig file contains agentsDir default") {
    val fs = FakeFileSystem()
    val ctx = RuntimeContext(fileSystem = fs)

    writeDefaultConfig(global = false, context = ctx)

    fs.read(defaultLocalConfigFile(ctx)) { readUtf8() } shouldContain "agentsDir"
  }

  test("writeDefaultConfig file contains ollamaURL default") {
    val fs = FakeFileSystem()
    val ctx = RuntimeContext(fileSystem = fs)

    writeDefaultConfig(global = false, context = ctx)

    fs.read(defaultLocalConfigFile(ctx)) { readUtf8() } shouldContain "ollamaURL"
  }

  test("writeDefaultConfig throws ConfigInitException when file already exists") {
    val fs = FakeFileSystem()
    val ctx = RuntimeContext(fileSystem = fs)

    fs.createDirectories(defaultLocalConfigFile(ctx).parent!!)
    fs.write(defaultLocalConfigFile(ctx)) { writeUtf8("{}") }

    val ex = shouldThrow<ConfigInitException> { writeDefaultConfig(global = false, context = ctx) }

    ex.message shouldContain "already exists"
  }

  test("writeDefaultConfig creates parent directories when they do not exist") {
    val fs = FakeFileSystem()
    val ctx = RuntimeContext(fileSystem = fs)

    writeDefaultConfig(global = true, context = ctx)

    fs.exists(defaultGlobalConfigFile(ctx)) shouldBe true
  }

  test("createGlobalAgentsDir creates the directory when it does not exist") {
    val fs = FakeFileSystem()
    val ctx = RuntimeContext(fileSystem = fs)

    val result = createGlobalAgentsDir(ctx)

    result shouldBe defaultGlobalAgentsDir(ctx)
    fs.exists(defaultGlobalAgentsDir(ctx)) shouldBe true
  }

  test("createGlobalAgentsDir is idempotent when directory already exists") {
    val fs = FakeFileSystem()
    val ctx = RuntimeContext(fileSystem = fs)

    fs.createDirectories(defaultGlobalAgentsDir(ctx))

    val result = createGlobalAgentsDir(ctx)

    result shouldBe defaultGlobalAgentsDir(ctx)
    fs.exists(defaultGlobalAgentsDir(ctx)) shouldBe true
  }

  test("defaultGlobalAgentsDir path contains 'agents'") {
    defaultGlobalAgentsDir(RuntimeContext()).toString() shouldContain "agents"
  }

  test("createGlobalCommandsDir creates the directory") {
    val fs = FakeFileSystem()
    val ctx = RuntimeContext(fileSystem = fs)

    val path = createGlobalCommandsDir(ctx)

    path shouldBe defaultGlobalCommandsDir(ctx)
    fs.exists(defaultGlobalCommandsDir(ctx)) shouldBe true
  }

  test("createGlobalCommandsDir is idempotent when directory already exists") {
    val fs = FakeFileSystem()
    val ctx = RuntimeContext(fileSystem = fs)

    fs.createDirectories(defaultGlobalCommandsDir(ctx))

    val path = createGlobalCommandsDir(ctx)

    path shouldBe defaultGlobalCommandsDir(ctx)
    fs.exists(defaultGlobalCommandsDir(ctx)) shouldBe true
  }

  test("defaultGlobalCommandsDir path contains 'commands'") {
    defaultGlobalCommandsDir(RuntimeContext()).toString() shouldContain "commands"
  }

  test("installPrepackagedCommands writes missing files to the commands directory") {
    val fs = FakeFileSystem()
    val ctx = RuntimeContext(fileSystem = fs)
    val dir = defaultGlobalCommandsDir(ctx)

    fs.createDirectories(dir)

    val copied = installPrepackagedCommands(mapOf("review-plan.md" to "---\ndescription: test\n---\nHello"), dir, fs)

    copied.size shouldBe 1
    copied[0] shouldBe dir / "review-plan.md"
    fs.read(dir / "review-plan.md") { readUtf8() } shouldContain "Hello"
  }

  test("installPrepackagedCommands does not overwrite an existing file") {
    val fs = FakeFileSystem()
    val ctx = RuntimeContext(fileSystem = fs)
    val dir = defaultGlobalCommandsDir(ctx)

    fs.createDirectories(dir)
    fs.write(dir / "review-plan.md") { writeUtf8("original") }

    val copied = installPrepackagedCommands(mapOf("review-plan.md" to "new content"), dir, fs)

    copied shouldBe emptyList()
    fs.read(dir / "review-plan.md") { readUtf8() } shouldBe "original"
  }

  test("installPrepackagedCommands returns empty list when commands map is empty") {
    val fs = FakeFileSystem()
    val ctx = RuntimeContext(fileSystem = fs)
    val dir = defaultGlobalCommandsDir(ctx)

    fs.createDirectories(dir)

    val copied = installPrepackagedCommands(emptyMap(), dir, fs)

    copied shouldBe emptyList()
  }

  test("installPrepackagedCommands copies only the missing files when some already exist") {
    val fs = FakeFileSystem()
    val ctx = RuntimeContext(fileSystem = fs)
    val dir = defaultGlobalCommandsDir(ctx)

    fs.createDirectories(dir)
    fs.write(dir / "existing.md") { writeUtf8("keep") }

    val copied = installPrepackagedCommands(mapOf("existing.md" to "new", "new.md" to "hello"), dir, fs)

    copied.size shouldBe 1
    copied[0] shouldBe dir / "new.md"
  }

  test("writeDefaultConfig(global = true) creates parent directories for global config") {
    val fs = FakeFileSystem()
    val ctx = RuntimeContext(fileSystem = fs)

    writeDefaultConfig(global = true, context = ctx)

    fs.exists(defaultGlobalConfigFile(ctx).parent!!) shouldBe true
    fs.exists(defaultGlobalConfigFile(ctx)) shouldBe true
  }

  test("installPrepackagedCommands throws ConfigInitException when a write fails") {
    val fs = FakeFileSystem()
    val ctx = RuntimeContext(fileSystem = fs)
    val dir = defaultGlobalCommandsDir(ctx)

    fs.createDirectories(dir)

    val ex =
      shouldThrow<ConfigInitException> {
        installPrepackagedCommands(mapOf("missing-parent/foo.md" to "content"), dir, fs)
      }

    ex.message shouldContain "Failed to write bundled command"
  }
}
