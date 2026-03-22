package com.commonsware.koogler.app

import com.github.ajalt.clikt.command.test
import de.infix.testBalloon.framework.core.testSuite
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain

val KooglerCommandTest by testSuite {
  test("--help exits with code 0") {
    val result = KooglerCommand().test("--help")

    result.statusCode shouldBe 0
  }

  test("--help output contains command name") {
    val result = KooglerCommand().test("--help")

    result.output shouldContain "koogler"
  }

  test("--help output lists the prompt option") {
    val result = KooglerCommand().test("--help")

    result.output shouldContain "--prompt"
  }
}
