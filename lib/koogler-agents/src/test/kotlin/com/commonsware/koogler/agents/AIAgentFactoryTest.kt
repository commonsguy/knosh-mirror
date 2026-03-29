package com.commonsware.koogler.agents

import de.infix.testBalloon.framework.core.testSuite
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain

val AIAgentFactoryTest by testSuite {
  // ── requireApiKey ─────────────────────────────────────────────────────────

  test("requireApiKey returns config value when present") {
    val result = requireApiKey("sk-from-config", "UNUSED_ENV", "test-provider") { null }

    result shouldBe "sk-from-config"
  }

  test("requireApiKey falls back to env var when config value is null") {
    val result =
      requireApiKey(null, "MY_API_KEY", "test-provider") { varName ->
        if (varName == "MY_API_KEY") "sk-from-env" else null
      }

    result shouldBe "sk-from-env"
  }

  test("requireApiKey throws when both config and env are missing") {
    shouldThrow<AgentConfigException> { requireApiKey(null, "MISSING_KEY", "test-provider") { null } }
  }

  test("requireApiKey error message identifies the provider") {
    shouldThrow<AgentConfigException> { requireApiKey(null, "MISSING_KEY", "test-provider") { null } }
      .message shouldContain "test-provider"
  }

  test("requireApiKey error message identifies the env var") {
    shouldThrow<AgentConfigException> { requireApiKey(null, "MISSING_KEY", "test-provider") { null } }
      .message shouldContain "MISSING_KEY"
  }

  test("requireApiKey prefers config value over env var") {
    val result = requireApiKey("sk-config", "MY_KEY", "test-provider") { "sk-env" }

    result shouldBe "sk-config"
  }
}
