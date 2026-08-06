package com.commonsware.knosh.agents

import de.infix.testBalloon.framework.core.testSuite
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.maps.shouldBeEmpty
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain

val McpHeaderResolverTest by testSuite {
  test("a whole-value {env:NAME} resolves to the environment variable's value") {
    val result =
      resolveMcpHeaders(mapOf("Authorization" to "{env:TOKEN}"), envLookup = { if (it == "TOKEN") "secret" else null })

    result shouldBe mapOf("Authorization" to "secret")
  }

  test("a variable set to the empty string resolves to the empty string") {
    val result = resolveMcpHeaders(mapOf("X-Empty" to "{env:EMPTY}"), envLookup = { if (it == "EMPTY") "" else null })

    result shouldBe mapOf("X-Empty" to "")
  }

  test("an unset variable throws naming the header and the variable") {
    val ex =
      shouldThrow<McpHeaderResolutionException> {
        resolveMcpHeaders(mapOf("Authorization" to "{env:MISSING}"), envLookup = { null })
      }

    ex.message shouldContain "Authorization"
    ex.message shouldContain "MISSING"
  }

  test("a value merely containing {env:...} as a substring passes through verbatim") {
    val result = resolveMcpHeaders(mapOf("X-Note" to "see {env:TOKEN} in docs"), envLookup = { "should-not-be-used" })

    result shouldBe mapOf("X-Note" to "see {env:TOKEN} in docs")
  }

  test("{env:} with an empty name passes through verbatim") {
    val result = resolveMcpHeaders(mapOf("X-Weird" to "{env:}"), envLookup = { "should-not-be-used" })

    result shouldBe mapOf("X-Weird" to "{env:}")
  }

  test("a plain literal value passes through unchanged") {
    val result = resolveMcpHeaders(mapOf("Accept" to "application/json"), envLookup = { "should-not-be-used" })

    result shouldBe mapOf("Accept" to "application/json")
  }

  test("header names are never interpolated") {
    val result = resolveMcpHeaders(mapOf("{env:NAME}" to "literal"), envLookup = { "should-not-be-used" })

    result shouldBe mapOf("{env:NAME}" to "literal")
  }

  test("an empty header map yields an empty map") {
    val result = resolveMcpHeaders(emptyMap(), envLookup = { "should-not-be-used" })

    result.shouldBeEmpty()
  }
}
