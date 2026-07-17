package com.commonsware.knosh.common

import de.infix.testBalloon.framework.core.testSuite
import io.kotest.matchers.shouldBe
import java.nio.file.Files
import java.nio.file.attribute.PosixFilePermission
import java.nio.file.attribute.PosixFilePermissions
import okio.Path.Companion.toOkioPath
import okio.Path.Companion.toPath

val PosixPermissionsTest by testSuite {
  test("existing file returns a non-null set reflecting its mode") {
    val nioPath = Files.createTempFile("posix-permissions-test", ".tmp")

    Files.setPosixFilePermissions(nioPath, PosixFilePermissions.fromString("rw-r--r--"))

    val permissions = defaultPosixPermissions(nioPath.toOkioPath())

    permissions shouldBe
      setOf(
        PosixFilePermission.OWNER_READ,
        PosixFilePermission.OWNER_WRITE,
        PosixFilePermission.GROUP_READ,
        PosixFilePermission.OTHERS_READ,
      )
  }

  test("non-existent path returns null") {
    val missing = "/no/such/path/for-posix-permissions-test".toPath()

    defaultPosixPermissions(missing) shouldBe null
  }
}
