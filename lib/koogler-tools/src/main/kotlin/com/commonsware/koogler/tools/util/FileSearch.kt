package com.commonsware.koogler.tools.util

import java.nio.file.FileSystems
import java.nio.file.Files
import java.nio.file.Path
import java.util.stream.Stream
import kotlin.io.path.isRegularFile

internal fun resolvePath(pathString: String): Path {
  val path = Path.of(pathString)

  return if (path.isAbsolute) path else Path.of(System.getProperty("user.dir")).resolve(path)
}

internal fun resolveSearchRoot(path: String?): Path {
  val cwd = Path.of(System.getProperty("user.dir"))

  return path?.let { Path.of(it) }?.let { if (it.isAbsolute) it else cwd.resolve(it) } ?: cwd
}

internal fun walkMatchingFiles(root: Path, globPattern: String?): Stream<Path> {
  val matcher = globPattern?.let { FileSystems.getDefault().getPathMatcher("glob:$it") }

  return Files.walk(root)
    .filter { it != root && it.isRegularFile() }
    .filter { path -> matcher == null || matcher.matches(root.relativize(path)) }
}
