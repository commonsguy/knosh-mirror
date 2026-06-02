package com.commonsware.knosh.tools.util

import java.nio.file.FileSystems
import okio.FileSystem
import okio.Path
import okio.Path.Companion.toPath

internal fun resolvePath(pathString: String, workingDir: Path): Path {
  val path = pathString.toPath()

  return if (path.isAbsolute) path else workingDir / pathString
}

internal fun resolveSearchRoot(pathString: String?, workingDir: Path): Path =
  pathString?.let {
    val path = it.toPath()
    if (path.isAbsolute) path else workingDir / it
  } ?: workingDir

internal fun walkMatchingFiles(root: Path, globPattern: String?, fileSystem: FileSystem): Sequence<Path> {
  val matcher = globPattern?.let { FileSystems.getDefault().getPathMatcher("glob:$it") }
  val nioRoot = java.nio.file.Path.of(root.toString())

  fun walk(dir: Path): Sequence<Path> = sequence {
    @Suppress("SwallowedException", "TooGenericExceptionCaught")
    try {
      for (child in fileSystem.list(dir)) {
        val meta = fileSystem.metadata(child)
        when {
          meta.isDirectory -> yieldAll(walk(child))
          meta.isRegularFile -> {
            if (matcher == null) {
              yield(child)
            } else {
              val rel = nioRoot.relativize(java.nio.file.Path.of(child.toString()))
              if (matcher.matches(rel)) yield(child)
            }
          }
        }
      }
    } catch (_: Exception) {
      // Silently skip directories that cannot be read
    }
  }

  return walk(root)
}
