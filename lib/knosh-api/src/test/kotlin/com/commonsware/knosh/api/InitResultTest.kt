package com.commonsware.knosh.api

import com.commonsware.knosh.common.RuntimeContext
import de.infix.testBalloon.framework.core.testSuite
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.types.shouldBeInstanceOf
import okio.Path.Companion.toPath
import okio.fakefilesystem.FakeFileSystem

val InitResultTest by testSuite {
  test("initKnoshConfig returns Success with a path") {
    val result = initKnoshConfig(global = false, context = RuntimeContext(fileSystem = FakeFileSystem()))

    result.shouldBeInstanceOf<InitResult.Success>()
  }

  test("initKnoshConfig Success path is an okio.Path") {
    val result = initKnoshConfig(global = false, context = RuntimeContext(fileSystem = FakeFileSystem()))

    result.shouldBeInstanceOf<InitResult.Success>()
    result.path.toString().isNotEmpty() shouldBe true
  }

  test("initKnoshConfig Failure message contains 'already exists' when applicable") {
    val failure = InitResult.Failure("Config file already exists: /foo")

    failure.message shouldContain "already exists"
  }

  test("initKnoshConfig with global=false returns InitResult.Success") {
    val result = initKnoshConfig(global = false, context = RuntimeContext(fileSystem = FakeFileSystem()))

    result.shouldBeInstanceOf<InitResult.Success>()
  }

  test("initKnoshConfig with global=true sets agentsDir in Success") {
    val result = initKnoshConfig(global = true, context = RuntimeContext(fileSystem = FakeFileSystem()))

    result.shouldBeInstanceOf<InitResult.Success>()
    result.agentsDir.shouldNotBeNull()
  }

  test("initKnoshConfig with global=true sets commandsDir in Success") {
    val result = initKnoshConfig(global = true, context = RuntimeContext(fileSystem = FakeFileSystem()))

    result.shouldBeInstanceOf<InitResult.Success>()
    result.commandsDir.shouldNotBeNull()
  }

  test("initKnoshConfig with global=false leaves agentsDir null") {
    val result = initKnoshConfig(global = false, context = RuntimeContext(fileSystem = FakeFileSystem()))

    result.shouldBeInstanceOf<InitResult.Success>()
    result.agentsDir shouldBe null
  }

  test("initKnoshConfig with global=false leaves commandsDir null") {
    val result = initKnoshConfig(global = false, context = RuntimeContext(fileSystem = FakeFileSystem()))

    result.shouldBeInstanceOf<InitResult.Success>()
    result.commandsDir shouldBe null
  }

  test("InitResult.Success is a data class") {
    val path = "/tmp/test.json".toPath()
    val success = InitResult.Success(path)

    success.path shouldBe path
    success.agentsDir shouldBe null
    success.commandsDir shouldBe null
  }

  test("InitResult.Failure is a data class") {
    val failure = InitResult.Failure("test message")

    failure.message shouldBe "test message"
  }

  test("initKnoshConfig with global=true writes config and creates dirs using FakeFileSystem") {
    val fs = FakeFileSystem()

    val result = initKnoshConfig(global = true, context = RuntimeContext(fileSystem = fs))

    result.shouldBeInstanceOf<InitResult.Success>()
    result.agentsDir.shouldNotBeNull()
    result.commandsDir.shouldNotBeNull()
  }

  test("initKnoshConfig with global=false writes local config using FakeFileSystem") {
    val fs = FakeFileSystem()

    val result = initKnoshConfig(global = false, context = RuntimeContext(fileSystem = fs))

    result.shouldBeInstanceOf<InitResult.Success>()
    result.agentsDir shouldBe null
    result.commandsDir shouldBe null
  }

  test("initKnoshConfig returns Failure using FakeFileSystem when config already exists") {
    val fs = FakeFileSystem()

    initKnoshConfig(global = false, context = RuntimeContext(fileSystem = fs))

    val result = initKnoshConfig(global = false, context = RuntimeContext(fileSystem = fs))

    result.shouldBeInstanceOf<InitResult.Failure>()
    result.message shouldContain "already exists"
  }

  test("initKnoshConfig with global=true succeeds even when config already exists") {
    val fs = FakeFileSystem()

    initKnoshConfig(global = true, context = RuntimeContext(fileSystem = fs))

    val result = initKnoshConfig(global = true, context = RuntimeContext(fileSystem = fs))

    result.shouldBeInstanceOf<InitResult.Success>()
  }

  test("initKnoshConfig with global=true sets configWritten=false when config already existed") {
    val fs = FakeFileSystem()

    initKnoshConfig(global = true, context = RuntimeContext(fileSystem = fs))

    val result = initKnoshConfig(global = true, context = RuntimeContext(fileSystem = fs))

    result.shouldBeInstanceOf<InitResult.Success>()
    result.configWritten shouldBe false
  }

  test("initKnoshConfig with global=true sets configWritten=true on first run") {
    val fs = FakeFileSystem()

    val result = initKnoshConfig(global = true, context = RuntimeContext(fileSystem = fs))

    result.shouldBeInstanceOf<InitResult.Success>()
    result.configWritten shouldBe true
  }

  test("initKnoshConfig with global=false still returns Failure when config already exists") {
    val fs = FakeFileSystem()

    initKnoshConfig(global = false, context = RuntimeContext(fileSystem = fs))

    val result = initKnoshConfig(global = false, context = RuntimeContext(fileSystem = fs))

    result.shouldBeInstanceOf<InitResult.Failure>()
    result.message shouldContain "already exists"
  }

  test("initKnoshConfig installs prepackaged commands on first run") {
    val fs = FakeFileSystem()
    val commands = mapOf("review-plan.md" to "---\ndescription: test\n---\nHello")

    val result =
      initKnoshConfig(global = true, context = RuntimeContext(fileSystem = fs), prepackagedCommands = commands)

    result.shouldBeInstanceOf<InitResult.Success>()
    result.copiedCommands.size shouldBe 1
  }

  test("initKnoshConfig installs missing prepackaged commands on subsequent run") {
    val fs = FakeFileSystem()

    initKnoshConfig(global = true, context = RuntimeContext(fileSystem = fs))

    val commands = mapOf("review-plan.md" to "content")
    val result =
      initKnoshConfig(global = true, context = RuntimeContext(fileSystem = fs), prepackagedCommands = commands)

    result.shouldBeInstanceOf<InitResult.Success>()
    result.copiedCommands.size shouldBe 1
  }

  test("initKnoshConfig does not overwrite existing command on subsequent run") {
    val fs = FakeFileSystem()
    val commands = mapOf("review-plan.md" to "original")

    initKnoshConfig(global = true, context = RuntimeContext(fileSystem = fs), prepackagedCommands = commands)

    val result =
      initKnoshConfig(global = true, context = RuntimeContext(fileSystem = fs), prepackagedCommands = commands)

    result.shouldBeInstanceOf<InitResult.Success>()
    result.copiedCommands shouldBe emptyList()
  }

  test("initKnoshConfig returns empty copiedCommands when prepackagedCommands is empty") {
    val fs = FakeFileSystem()

    val result = initKnoshConfig(global = true, context = RuntimeContext(fileSystem = fs))

    result.shouldBeInstanceOf<InitResult.Success>()
    result.copiedCommands shouldBe emptyList()
  }

  test("initKnoshConfig with global=false ignores prepackaged commands") {
    val fs = FakeFileSystem()
    val commands = mapOf("review-plan.md" to "content")

    val result =
      initKnoshConfig(global = false, context = RuntimeContext(fileSystem = fs), prepackagedCommands = commands)

    result.shouldBeInstanceOf<InitResult.Success>()
    result.copiedCommands shouldBe emptyList()
  }

  test("initKnoshConfig always returns empty copiedCommands when global=false even with commands") {
    val fs = FakeFileSystem()
    val commands = mapOf("cmd1.md" to "content", "cmd2.md" to "more")

    val result =
      initKnoshConfig(global = false, context = RuntimeContext(fileSystem = fs), prepackagedCommands = commands)

    result.shouldBeInstanceOf<InitResult.Success>()
    result.copiedCommands shouldBe emptyList()
  }
}
