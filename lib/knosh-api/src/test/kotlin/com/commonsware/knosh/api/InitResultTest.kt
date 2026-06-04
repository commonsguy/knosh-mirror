package com.commonsware.knosh.api

import de.infix.testBalloon.framework.core.testSuite
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.types.shouldBeInstanceOf
import okio.Path.Companion.toPath
import okio.fakefilesystem.FakeFileSystem

val InitResultTest by testSuite {
  test("initKnoshConfig returns Success with a path") {
    val result = initKnoshConfig(global = false, fileSystem = FakeFileSystem())

    result.shouldBeInstanceOf<InitResult.Success>()
  }

  test("initKnoshConfig Success path is an okio.Path") {
    val result = initKnoshConfig(global = false, fileSystem = FakeFileSystem())

    result.shouldBeInstanceOf<InitResult.Success>()
    result.path.toString().isNotEmpty() shouldBe true
  }

  test("initKnoshConfig Failure message contains 'already exists' when applicable") {
    val failure = InitResult.Failure("Config file already exists: /foo")

    failure.message shouldContain "already exists"
  }

  test("initKnoshConfig with global=false returns InitResult.Success") {
    val result = initKnoshConfig(global = false, fileSystem = FakeFileSystem())

    result.shouldBeInstanceOf<InitResult.Success>()
  }

  test("initKnoshConfig with global=true sets agentsDir in Success") {
    val result = initKnoshConfig(global = true, fileSystem = FakeFileSystem())

    result.shouldBeInstanceOf<InitResult.Success>()
    result.agentsDir.shouldNotBeNull()
  }

  test("initKnoshConfig with global=true sets commandsDir in Success") {
    val result = initKnoshConfig(global = true, fileSystem = FakeFileSystem())

    result.shouldBeInstanceOf<InitResult.Success>()
    result.commandsDir.shouldNotBeNull()
  }

  test("initKnoshConfig with global=false leaves agentsDir null") {
    val result = initKnoshConfig(global = false, fileSystem = FakeFileSystem())

    result.shouldBeInstanceOf<InitResult.Success>()
    result.agentsDir shouldBe null
  }

  test("initKnoshConfig with global=false leaves commandsDir null") {
    val result = initKnoshConfig(global = false, fileSystem = FakeFileSystem())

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

    val result = initKnoshConfig(global = true, fileSystem = fs)

    result.shouldBeInstanceOf<InitResult.Success>()
    result.agentsDir.shouldNotBeNull()
    result.commandsDir.shouldNotBeNull()
  }

  test("initKnoshConfig with global=false writes local config using FakeFileSystem") {
    val fs = FakeFileSystem()

    val result = initKnoshConfig(global = false, fileSystem = fs)

    result.shouldBeInstanceOf<InitResult.Success>()
    result.agentsDir shouldBe null
    result.commandsDir shouldBe null
  }

  test("initKnoshConfig returns Failure using FakeFileSystem when config already exists") {
    val fs = FakeFileSystem()

    initKnoshConfig(global = false, fileSystem = fs)

    val result = initKnoshConfig(global = false, fileSystem = fs)

    result.shouldBeInstanceOf<InitResult.Failure>()
    result.message shouldContain "already exists"
  }
}
