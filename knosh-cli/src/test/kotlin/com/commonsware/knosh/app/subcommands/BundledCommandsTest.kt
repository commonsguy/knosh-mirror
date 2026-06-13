package com.commonsware.knosh.app.subcommands

import de.infix.testBalloon.framework.core.testSuite
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.maps.shouldBeEmpty
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain

/** Tests for [loadBundledCommands]. */
val BundledCommandsTest by testSuite {
  test("default loadBundledCommands resolves review-plan.md from the real classpath") {
    val bundled = loadBundledCommands()

    bundled.keys shouldContain "review-plan.md"
    bundled.getValue("review-plan.md") shouldContain "---"
  }

  test("missing index file throws IllegalStateException") {
    val ex = shouldThrow<IllegalStateException> { loadBundledCommands { null } }

    ex.message!! shouldContain "_index.txt"
  }

  test("index entry whose resource is missing throws IllegalStateException") {
    val resources = mapOf("/knosh/bundled-commands/_index.txt" to "ghost.md\n")

    val ex = shouldThrow<IllegalStateException> { loadBundledCommands { resources[it] } }

    ex.message!! shouldContain "ghost.md"
  }

  test("blank and whitespace-only index lines are skipped") {
    val resources =
      mapOf(
        "/knosh/bundled-commands/_index.txt" to "review-plan.md\n\n   \n",
        "/knosh/bundled-commands/review-plan.md" to "body",
      )

    val bundled = loadBundledCommands { resources[it] }

    bundled shouldBe mapOf("review-plan.md" to "body")
  }

  test("empty index returns an empty map") {
    val resources = mapOf("/knosh/bundled-commands/_index.txt" to "")

    val bundled = loadBundledCommands { resources[it] }

    bundled.shouldBeEmpty()
  }
}
