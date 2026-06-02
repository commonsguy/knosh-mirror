package com.commonsware.knosh.common

import okio.FileSystem
import okio.Path.Companion.toPath

/**
 * Cross-cutting runtime concerns injected once at the top of the dependency tree and read by code that touches the
 * environment.
 *
 * In this release the only concern exposed is [fileSystem]. Future revisions will add fields such as working directory,
 * user home, and environment-variable lookup as the migration to okio reaches each call site. Because callers consume
 * the whole context handle (`factory.context.fileSystem` etc.), no constructor signature changes will be needed when
 * those fields appear.
 *
 * @property fileSystem the [FileSystem] used for all filesystem I/O; defaults to [FileSystem.SYSTEM]
 * @property workingDir the [okio.Path] to the current working directory; defaults to the `user.dir` system property
 */
public class RuntimeContext(
  public val fileSystem: FileSystem = FileSystem.SYSTEM,
  public val workingDir: okio.Path = System.getProperty("user.dir").toPath(),
)
