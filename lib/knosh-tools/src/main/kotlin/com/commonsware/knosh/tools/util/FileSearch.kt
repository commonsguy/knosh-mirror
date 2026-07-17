package com.commonsware.knosh.tools.util

import com.commonsware.knosh.common.resolveAndNormalize
import java.nio.file.FileSystems
import okio.FileSystem
import okio.Path

internal fun resolvePath(pathString: String, workingDir: Path, userHome: Path): Path =
  resolveAndNormalize(pathString, workingDir, userHome)

internal fun resolveSearchRoot(pathString: String?, workingDir: Path, userHome: Path): Path =
  pathString?.let { resolveAndNormalize(it, workingDir, userHome) } ?: workingDir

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
