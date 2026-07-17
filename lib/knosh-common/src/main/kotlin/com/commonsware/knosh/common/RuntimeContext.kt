package com.commonsware.knosh.common

import java.nio.file.attribute.PosixFilePermission
import okio.FileSystem
import okio.Path.Companion.toPath

/**
 * Cross-cutting runtime concerns injected once at the top of the dependency tree and read by code that touches the
 * environment.
 *
 * Callers consume the whole context handle (`factory.context.fileSystem` etc.), so adding a new concern here does not
 * change any constructor call site that already passes the context through.
 *
 * @property fileSystem the [FileSystem] used for all filesystem I/O; defaults to [FileSystem.SYSTEM]
 * @property workingDir the [okio.Path] to the current working directory; defaults to the `user.dir` system property
 * @property userHome the [okio.Path] to the current user's home directory; defaults to the `user.home` system property
 * @property envLookup reads an environment variable by name, returning `null` when unset; defaults to [System.getenv]
 * @property posixPermissions reads a path's POSIX permission bits, returning `null` when the path does not exist or the
 *   filesystem has no POSIX view (e.g. Windows); defaults to [defaultPosixPermissions]
 */
public class RuntimeContext(
  public val fileSystem: FileSystem = FileSystem.SYSTEM,
  public val workingDir: okio.Path = System.getProperty("user.dir").toPath(),
  public val userHome: okio.Path = System.getProperty("user.home").toPath(),
  public val envLookup: (String) -> String? = System::getenv,
  public val posixPermissions: (okio.Path) -> Set<PosixFilePermission>? = ::defaultPosixPermissions,
)
