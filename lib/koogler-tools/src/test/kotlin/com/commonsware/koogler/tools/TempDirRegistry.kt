package com.commonsware.koogler.tools

import java.nio.file.Files
import java.nio.file.Path

internal class TempDirRegistry {
  private val dirs = mutableListOf<Path>()

  fun create(prefix: String): Path = Files.createTempDirectory(prefix).also { dirs.add(it) }

  fun create(parent: Path, prefix: String): Path = Files.createTempDirectory(parent, prefix).also { dirs.add(it) }

  fun deleteAll() = dirs.forEach { it.toFile().deleteRecursively() }
}
