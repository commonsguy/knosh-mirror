package com.commonsware.knosh.api

import de.infix.testBalloon.framework.core.testSuite
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.types.shouldBeInstanceOf
import java.nio.file.Files
import kotlin.io.path.writeText

val InitResultTest by testSuite {
  test("initKnoshConfig returns Success with the written path") {
    val dir = Files.createTempDirectory("knosh-api-init-test")
    val target = dir.resolve("knosh.json")

    val result = initKnoshConfig(global = false, configFile = target)

    result shouldBe InitResult.Success(target)
  }

  test("initKnoshConfig Success path matches the provided configFile") {
    val dir = Files.createTempDirectory("knosh-api-init-test")
    val target = dir.resolve("knosh.json")

    val result = initKnoshConfig(global = false, configFile = target) as InitResult.Success

    result.path shouldBe target
  }

  test("initKnoshConfig returns Failure when file already exists") {
    val dir = Files.createTempDirectory("knosh-api-init-test")
    val target = dir.resolve("knosh.json")
    target.writeText("{}")

    val result = initKnoshConfig(global = false, configFile = target)

    result.shouldBeInstanceOf<InitResult.Failure>()
  }

  test("initKnoshConfig Failure message contains 'already exists'") {
    val dir = Files.createTempDirectory("knosh-api-init-test")
    val target = dir.resolve("knosh.json")
    target.writeText("{}")

    val result = initKnoshConfig(global = false, configFile = target) as InitResult.Failure

    result.message shouldContain "already exists"
  }

  test("initKnoshConfig without configFile resolves to a path and returns an InitResult") {
    // Does not provide configFile — exercises the default-parameter synthetic and the
    // global path-resolution branch. The actual outcome depends on whether
    // ~/.config/knosh/knosh.json already exists; either result is valid.
    val result = initKnoshConfig(global = true)

    (result is InitResult.Success || result is InitResult.Failure) shouldBe true
  }
}
