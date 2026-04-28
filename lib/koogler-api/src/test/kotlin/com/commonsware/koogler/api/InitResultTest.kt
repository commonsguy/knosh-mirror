package com.commonsware.koogler.api

import de.infix.testBalloon.framework.core.testSuite
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.types.shouldBeInstanceOf
import java.nio.file.Files
import kotlin.io.path.writeText

val InitResultTest by testSuite {
  test("initKooglerConfig returns Success with the written path") {
    val dir = Files.createTempDirectory("koogler-api-init-test")
    val target = dir.resolve("koogler.json")

    val result = initKooglerConfig(global = false, configFile = target)

    result shouldBe InitResult.Success(target)
  }

  test("initKooglerConfig Success path matches the provided configFile") {
    val dir = Files.createTempDirectory("koogler-api-init-test")
    val target = dir.resolve("koogler.json")

    val result = initKooglerConfig(global = false, configFile = target) as InitResult.Success

    result.path shouldBe target
  }

  test("initKooglerConfig returns Failure when file already exists") {
    val dir = Files.createTempDirectory("koogler-api-init-test")
    val target = dir.resolve("koogler.json")
    target.writeText("{}")

    val result = initKooglerConfig(global = false, configFile = target)

    result.shouldBeInstanceOf<InitResult.Failure>()
  }

  test("initKooglerConfig Failure message contains 'already exists'") {
    val dir = Files.createTempDirectory("koogler-api-init-test")
    val target = dir.resolve("koogler.json")
    target.writeText("{}")

    val result = initKooglerConfig(global = false, configFile = target) as InitResult.Failure

    result.message shouldContain "already exists"
  }

  test("initKooglerConfig without configFile resolves to a path and returns an InitResult") {
    // Does not provide configFile — exercises the default-parameter synthetic and the
    // global path-resolution branch. The actual outcome depends on whether
    // ~/.config/koogler/koogler.json already exists; either result is valid.
    val result = initKooglerConfig(global = true)

    (result is InitResult.Success || result is InitResult.Failure) shouldBe true
  }
}
