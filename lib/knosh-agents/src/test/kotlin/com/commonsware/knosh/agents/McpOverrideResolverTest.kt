package com.commonsware.knosh.agents

import de.infix.testBalloon.framework.core.testSuite
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain

val McpOverrideResolverTest by testSuite {
  // resolveEffectiveEnabled

  test("no matching override falls back to the global value") {
    val result = resolveEffectiveEnabled("github", globalEnabled = true, overrides = emptyMap())

    result.effectiveEnabled shouldBe true
    result.overridden shouldBe false
  }

  test("an exact handle match overrides the global value") {
    val result = resolveEffectiveEnabled("github", globalEnabled = true, overrides = mapOf("github" to false))

    result.effectiveEnabled shouldBe false
    result.overridden shouldBe true
  }

  test("an exact match wins over a matching glob") {
    val overrides = linkedMapOf("git*" to false, "github" to true)

    val result = resolveEffectiveEnabled("github", globalEnabled = false, overrides = overrides)

    result.effectiveEnabled shouldBe true
    result.overridden shouldBe true
  }

  test("among matching globs, the last one in source order wins") {
    val overrides = linkedMapOf("*" to false, "git*" to true, "gith*" to false)

    val result = resolveEffectiveEnabled("github", globalEnabled = true, overrides = overrides)

    result.effectiveEnabled shouldBe false
    result.overridden shouldBe true
  }

  test("a non-matching glob does not override the global value") {
    val result = resolveEffectiveEnabled("github", globalEnabled = true, overrides = mapOf("jira-*" to false))

    result.effectiveEnabled shouldBe true
    result.overridden shouldBe false
  }

  test("a glob using ? matches exactly one character") {
    val result = resolveEffectiveEnabled("jira1", globalEnabled = true, overrides = mapOf("jira?" to false))

    result.effectiveEnabled shouldBe false
    result.overridden shouldBe true
  }

  // validateMcpOverrideHandles

  test("an exact handle naming a known server does not throw") {
    validateMcpOverrideHandles("reviewer", mapOf("github" to false), knownHandles = setOf("github", "jira"))
  }

  test("a glob matching zero known servers does not throw") {
    validateMcpOverrideHandles("reviewer", mapOf("nothing-matches-*" to false), knownHandles = setOf("github"))
  }

  test("an exact handle naming no configured server throws AgentConfigException") {
    val ex =
      shouldThrow<AgentConfigException> {
        validateMcpOverrideHandles("reviewer", mapOf("gtihub" to false), knownHandles = setOf("github"))
      }

    ex.message shouldContain "reviewer"
    ex.message shouldContain "gtihub"
  }
}
