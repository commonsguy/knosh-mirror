package com.commonsware.knosh.agents

import de.infix.testBalloon.framework.core.testSuite
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.string.shouldContain
import java.nio.file.attribute.PosixFilePermission
import okio.Path.Companion.toPath

val ConfigPermissionAdvisorTest by testSuite {
  val file = "/config/knosh.json".toPath()
  val dir = file.parent!!
  val safeFilePermissions =
    setOf(
      PosixFilePermission.OWNER_READ,
      PosixFilePermission.OWNER_WRITE,
      PosixFilePermission.GROUP_READ,
      PosixFilePermission.OTHERS_READ,
    )
  val safeDirPermissions =
    setOf(
      PosixFilePermission.OWNER_READ,
      PosixFilePermission.OWNER_WRITE,
      PosixFilePermission.OWNER_EXECUTE,
      PosixFilePermission.GROUP_READ,
      PosixFilePermission.GROUP_EXECUTE,
      PosixFilePermission.OTHERS_READ,
      PosixFilePermission.OTHERS_EXECUTE,
    )

  test("world-writable file produces one warning naming the file") {
    val warnings = mutableListOf<String>()
    val permissions: (okio.Path) -> Set<PosixFilePermission>? = { path ->
      when (path) {
        file -> safeFilePermissions + PosixFilePermission.OTHERS_WRITE
        dir -> safeDirPermissions
        else -> null
      }
    }

    warnOnInsecureConfigPermissions(listOf(file), permissions, warnings::add)

    warnings shouldHaveSize 1
    warnings[0] shouldContain file.toString()
  }

  test("world-writable parent directory produces one warning naming the directory") {
    val warnings = mutableListOf<String>()
    val permissions: (okio.Path) -> Set<PosixFilePermission>? = { path ->
      when (path) {
        file -> safeFilePermissions
        dir -> safeDirPermissions + PosixFilePermission.OTHERS_WRITE
        else -> null
      }
    }

    warnOnInsecureConfigPermissions(listOf(file), permissions, warnings::add)

    warnings shouldHaveSize 1
    warnings[0] shouldContain dir.toString()
  }

  test("world-writable file and parent directory produce two warnings") {
    val warnings = mutableListOf<String>()
    val permissions: (okio.Path) -> Set<PosixFilePermission>? = { path ->
      when (path) {
        file -> safeFilePermissions + PosixFilePermission.OTHERS_WRITE
        dir -> safeDirPermissions + PosixFilePermission.OTHERS_WRITE
        else -> null
      }
    }

    warnOnInsecureConfigPermissions(listOf(file), permissions, warnings::add)

    warnings shouldHaveSize 2
    warnings[0] shouldContain file.toString()
    warnings[1] shouldContain dir.toString()
  }

  test("safe file and directory permissions produce no warnings") {
    val warnings = mutableListOf<String>()
    val permissions: (okio.Path) -> Set<PosixFilePermission>? = { path ->
      when (path) {
        file -> safeFilePermissions
        dir -> safeDirPermissions
        else -> null
      }
    }

    warnOnInsecureConfigPermissions(listOf(file), permissions, warnings::add)

    warnings.shouldBeEmpty()
  }

  test("null permissions from the seam produce no warnings") {
    val warnings = mutableListOf<String>()
    val permissions: (okio.Path) -> Set<PosixFilePermission>? = { null }

    warnOnInsecureConfigPermissions(listOf(file), permissions, warnings::add)

    warnings.shouldBeEmpty()
  }
}
