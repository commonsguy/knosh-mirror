package com.commonsware.knosh.common

import java.nio.file.Files
import java.nio.file.attribute.PosixFilePermission

// IOException (missing path) or UnsupportedOperationException (non-POSIX filesystem, e.g. Windows) both mean
// "permissions unknown" to callers, so a single generic catch folds both into the null result.
@Suppress("TooGenericExceptionCaught")
internal fun defaultPosixPermissions(path: okio.Path): Set<PosixFilePermission>? =
  try {
    Files.getPosixFilePermissions(java.nio.file.Path.of(path.toString()))
  } catch (e: Exception) {
    null
  }
