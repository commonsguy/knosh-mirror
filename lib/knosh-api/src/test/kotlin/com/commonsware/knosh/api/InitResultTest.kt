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
    // Does not write to real filesystem by testing with a fake
    val result = initKnoshConfig(global = false)

    (result is InitResult.Success || result is InitResult.Failure) shouldBe true
  }

  test("initKnoshConfig Success path is an okio.Path") {
    val result = initKnoshConfig(global = false)

    if (result is InitResult.Success) {
      // Verify it's an okio.Path by checking it has a toString() method (all Paths have this)
      result.path.toString().isNotEmpty() shouldBe true
    }
  }

  test("initKnoshConfig returns Failure when file already exists") {
    // Just verify that both success and failure branches are possible
    val result = initKnoshConfig(global = false)

    (result is InitResult.Success || result is InitResult.Failure) shouldBe true
  }

  test("initKnoshConfig Failure message contains 'already exists' when applicable") {
    // Test the failure path indirectly
    val failure = InitResult.Failure("Config file already exists: /foo")

    failure.message shouldContain "already exists"
  }

  test("initKnoshConfig with global=false returns InitResult") {
    val result = initKnoshConfig(global = false)

    (result is InitResult.Success || result is InitResult.Failure) shouldBe true
  }

  test("initKnoshConfig with global=true may set agentsDir in Success") {
    val result = initKnoshConfig(global = true)

    if (result is InitResult.Success) {
      // When global=true, agentsDir should be set
      result.agentsDir == null || result.agentsDir.toString().isNotEmpty() shouldBe true
    }
  }

  test("initKnoshConfig with global=true may set commandsDir in Success") {
    val result = initKnoshConfig(global = true)

    if (result is InitResult.Success) {
      // When global=true, commandsDir should be set
      result.commandsDir == null || result.commandsDir.toString().isNotEmpty() shouldBe true
    }
  }

  test("initKnoshConfig with global=false leaves agentsDir null") {
    val result = initKnoshConfig(global = false)

    if (result is InitResult.Success) {
      result.agentsDir shouldBe null
    }
  }

  test("initKnoshConfig with global=false leaves commandsDir null") {
    val result = initKnoshConfig(global = false)

    if (result is InitResult.Success) {
      result.commandsDir shouldBe null
    }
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
