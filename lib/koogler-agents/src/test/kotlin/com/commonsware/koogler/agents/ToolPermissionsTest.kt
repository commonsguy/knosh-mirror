package com.commonsware.koogler.agents

import ai.koog.agents.core.tools.ToolException
import de.infix.testBalloon.framework.core.testSuite
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.string.shouldContain

val ToolPermissionsTest by testSuite {
  // ── tool not in permissions map ────────────────────────────────────────────

  test("tool not in permissions map is allowed — no paths") {
    checkToolPermissions("my-tool", emptyList(), emptyMap())
    // no exception → allowed
  }

  test("tool not in permissions map is allowed — with paths") {
    checkToolPermissions("my-tool", listOf("/some/path"), emptyMap())
  }

  // ── no-path tool with a single wildcard rule ───────────────────────────────

  test("no-path tool with single allow-all rule is allowed") {
    val permissions = mapOf("my-tool" to listOf(ToolPermission("*", isAllowed = true)))
    checkToolPermissions("my-tool", emptyList(), permissions)
  }

  test("no-path tool with single deny-all rule is blocked") {
    val permissions = mapOf("my-tool" to listOf(ToolPermission("*", isAllowed = false)))

    shouldThrow<ToolException.ValidationFailure> { checkToolPermissions("my-tool", emptyList(), permissions) }
      .message shouldContain "my-tool"
  }

  test("no-path tool with single deny-all rule error message identifies the rule") {
    val permissions = mapOf("my-tool" to listOf(ToolPermission("*", isAllowed = false)))

    shouldThrow<ToolException.ValidationFailure> { checkToolPermissions("my-tool", emptyList(), permissions) }
      .message shouldContain "*"
  }

  // ── no-path tool config errors ─────────────────────────────────────────────

  test("no-path tool with multiple rules is a config error") {
    val permissions =
      mapOf("my-tool" to listOf(ToolPermission("*", isAllowed = true), ToolPermission("other", isAllowed = false)))

    shouldThrow<ToolException.ValidationFailure> { checkToolPermissions("my-tool", emptyList(), permissions) }
      .message shouldContain "my-tool"
  }

  test("no-path tool with single non-wildcard rule is a config error") {
    val permissions = mapOf("my-tool" to listOf(ToolPermission("/some/pattern", isAllowed = true)))

    shouldThrow<ToolException.ValidationFailure> { checkToolPermissions("my-tool", emptyList(), permissions) }
      .message shouldContain "/some/pattern"
  }

  // ── path-bearing tool: allowed ─────────────────────────────────────────────

  test("path-bearing tool where last matching rule allows is permitted") {
    val permissions =
      mapOf("my-tool" to listOf(ToolPermission("/denied/**", isAllowed = false), ToolPermission("*", isAllowed = true)))
    checkToolPermissions("my-tool", listOf("/allowed/file.kt"), permissions)
  }

  test("path-bearing tool where wildcard base rule allows is permitted") {
    val permissions = mapOf("my-tool" to listOf(ToolPermission("*", isAllowed = true)))
    checkToolPermissions("my-tool", listOf("/any/path/file.kt"), permissions)
  }

  // ── path-bearing tool: last matching rule denies ───────────────────────────

  test("path-bearing tool where last matching rule denies is blocked") {
    val permissions =
      mapOf("my-tool" to listOf(ToolPermission("*", isAllowed = true), ToolPermission("/denied/**", isAllowed = false)))

    shouldThrow<ToolException.ValidationFailure> {
        checkToolPermissions("my-tool", listOf("/denied/file.kt"), permissions)
      }
      .message shouldContain "my-tool"
  }

  test("path-bearing tool blocked error message identifies the path") {
    val permissions =
      mapOf("my-tool" to listOf(ToolPermission("*", isAllowed = true), ToolPermission("/denied/**", isAllowed = false)))

    shouldThrow<ToolException.ValidationFailure> {
        checkToolPermissions("my-tool", listOf("/denied/file.kt"), permissions)
      }
      .message shouldContain "/denied/file.kt"
  }

  test("path-bearing tool blocked error message identifies the rule") {
    val permissions =
      mapOf("my-tool" to listOf(ToolPermission("*", isAllowed = true), ToolPermission("/denied/**", isAllowed = false)))

    shouldThrow<ToolException.ValidationFailure> {
        checkToolPermissions("my-tool", listOf("/denied/file.kt"), permissions)
      }
      .message shouldContain "/denied/**"
  }

  // ── path-bearing tool: no matching rule (config error) ────────────────────

  test("path-bearing tool with no matching rule for a path is a config error") {
    val permissions = mapOf("my-tool" to listOf(ToolPermission("/specific/**", isAllowed = true)))

    shouldThrow<ToolException.ValidationFailure> {
        checkToolPermissions("my-tool", listOf("/unmatched/file.kt"), permissions)
      }
      .message shouldContain "my-tool"
  }

  test("no-matching-rule config error message identifies the path") {
    val permissions = mapOf("my-tool" to listOf(ToolPermission("/specific/**", isAllowed = true)))

    shouldThrow<ToolException.ValidationFailure> {
        checkToolPermissions("my-tool", listOf("/unmatched/file.kt"), permissions)
      }
      .message shouldContain "/unmatched/file.kt"
  }

  // ── multiple paths ─────────────────────────────────────────────────────────

  test("all paths allowed when each matches an allow rule") {
    val permissions = mapOf("my-tool" to listOf(ToolPermission("*", isAllowed = true)))
    checkToolPermissions("my-tool", listOf("/a/file.kt", "/b/file.kt"), permissions)
  }

  test("first denied path blocks execution") {
    val permissions =
      mapOf("my-tool" to listOf(ToolPermission("*", isAllowed = true), ToolPermission("/denied/**", isAllowed = false)))

    shouldThrow<ToolException.ValidationFailure> {
        checkToolPermissions("my-tool", listOf("/allowed/file.kt", "/denied/secret.kt"), permissions)
      }
      .message shouldContain "/denied/secret.kt"
  }
}
