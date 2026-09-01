package com.commonsware.knosh.common

import de.infix.testBalloon.framework.core.testSuite
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.string.shouldContain
import okio.Path.Companion.toPath

val ToolPermissionsTest by testSuite {
  val home = System.getProperty("user.home")
  val userHome = home.toPath()
  val workingDir = "/proj".toPath()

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

    shouldThrow<PermissionCheckException> { checkToolPermissions("my-tool", emptyList(), permissions) }
      .message shouldContain "my-tool"
  }

  test("no-path tool with single deny-all rule error message identifies the rule") {
    val permissions = mapOf("my-tool" to listOf(ToolPermission("*", isAllowed = false)))

    shouldThrow<PermissionCheckException> { checkToolPermissions("my-tool", emptyList(), permissions) }
      .message shouldContain "*"
  }

  // ── no-path tool config errors ─────────────────────────────────────────────

  test("no-path tool with multiple rules is a config error") {
    val permissions =
      mapOf("my-tool" to listOf(ToolPermission("*", isAllowed = true), ToolPermission("other", isAllowed = false)))

    shouldThrow<PermissionCheckException> { checkToolPermissions("my-tool", emptyList(), permissions) }
      .message shouldContain "my-tool"
  }

  test("no-path tool with single non-wildcard rule is a config error") {
    val permissions = mapOf("my-tool" to listOf(ToolPermission("/some/pattern", isAllowed = true)))

    shouldThrow<PermissionCheckException> { checkToolPermissions("my-tool", emptyList(), permissions) }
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

    shouldThrow<PermissionCheckException> { checkToolPermissions("my-tool", listOf("/denied/file.kt"), permissions) }
      .message shouldContain "my-tool"
  }

  test("path-bearing tool blocked error message identifies the path") {
    val permissions =
      mapOf("my-tool" to listOf(ToolPermission("*", isAllowed = true), ToolPermission("/denied/**", isAllowed = false)))

    shouldThrow<PermissionCheckException> { checkToolPermissions("my-tool", listOf("/denied/file.kt"), permissions) }
      .message shouldContain "/denied/file.kt"
  }

  test("path-bearing tool blocked error message identifies the rule") {
    val permissions =
      mapOf("my-tool" to listOf(ToolPermission("*", isAllowed = true), ToolPermission("/denied/**", isAllowed = false)))

    shouldThrow<PermissionCheckException> { checkToolPermissions("my-tool", listOf("/denied/file.kt"), permissions) }
      .message shouldContain "/denied/**"
  }

  // ── path-bearing tool: no matching rule (config error) ────────────────────

  test("path-bearing tool with no matching rule for a path is a config error") {
    val permissions = mapOf("my-tool" to listOf(ToolPermission("/specific/**", isAllowed = true)))

    shouldThrow<PermissionCheckException> { checkToolPermissions("my-tool", listOf("/unmatched/file.kt"), permissions) }
      .message shouldContain "my-tool"
  }

  test("no-matching-rule config error message identifies the path") {
    val permissions = mapOf("my-tool" to listOf(ToolPermission("/specific/**", isAllowed = true)))

    shouldThrow<PermissionCheckException> { checkToolPermissions("my-tool", listOf("/unmatched/file.kt"), permissions) }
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

    shouldThrow<PermissionCheckException> {
        checkToolPermissions("my-tool", listOf("/allowed/file.kt", "/denied/secret.kt"), permissions)
      }
      .message shouldContain "/denied/secret.kt"
  }

  // ── relative patterns (resolved against workingDir/userHome) ──────────────

  test("relative pattern allows a matching absolute path") {
    val permissions =
      mapOf("my-tool" to listOf(ToolPermission("*", isAllowed = false), ToolPermission("src/*", isAllowed = true)))
    checkToolPermissions("my-tool", listOf("/proj/src/file.kt"), permissions, workingDir, userHome)
  }

  test("relative pattern does not match a path outside the working directory") {
    val permissions =
      mapOf("my-tool" to listOf(ToolPermission("*", isAllowed = true), ToolPermission("src/*", isAllowed = false)))
    checkToolPermissions("my-tool", listOf("/other/file.kt"), permissions, workingDir, userHome)
  }

  test("wildcard base rule still matches a path outside the working directory") {
    val permissions = mapOf("my-tool" to listOf(ToolPermission("*", isAllowed = true)))
    checkToolPermissions("my-tool", listOf("/anywhere/file.kt"), permissions, workingDir, userHome)
  }

  test("tilde-rooted pattern allows a matching path") {
    val permissions =
      mapOf("my-tool" to listOf(ToolPermission("*", isAllowed = false), ToolPermission("~/notes/*", isAllowed = true)))
    checkToolPermissions("my-tool", listOf("$home/notes/file.txt"), permissions, workingDir, userHome)
  }

  test("dot-dot in the received path cannot escape a resolved allow rule (Defect B regression)") {
    val permissions =
      mapOf(
        "my-tool" to listOf(ToolPermission("*", isAllowed = false), ToolPermission("/proj/src/*", isAllowed = true))
      )

    shouldThrow<PermissionCheckException> {
      checkToolPermissions("my-tool", listOf("/proj/src/../secrets.txt"), permissions, workingDir, userHome)
    }
  }
}
