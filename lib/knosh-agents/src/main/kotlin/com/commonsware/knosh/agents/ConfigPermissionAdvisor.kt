package com.commonsware.knosh.agents

import java.nio.file.attribute.PosixFilePermission
import okio.Path

/**
 * Warns, via [warn], about any of [configFiles] — or its parent directory — that is world-writable per [permissions].
 *
 * A world-writable config file or directory lets any local user rewrite trusted settings, so this surfaces the exposure
 * without refusing to load the config. A `null` result from [permissions] (missing path, or a filesystem with no POSIX
 * view) is treated as "nothing to warn about" for that path.
 *
 * @param configFiles the config file paths to check, along with their immediate parent directories
 * @param permissions reads a path's POSIX permission bits, or `null` if unknown
 * @param warn the sink that receives one message per world-writable file or directory found
 */
internal fun warnOnInsecureConfigPermissions(
  configFiles: List<Path>,
  permissions: (Path) -> Set<PosixFilePermission>?,
  warn: (String) -> Unit,
) {
  for (file in configFiles) {
    val filePermissions = permissions(file)

    if (filePermissions != null && PosixFilePermission.OTHERS_WRITE in filePermissions) {
      warn("Config file '$file' is world-writable; any local user can modify it.")
    }

    val parent = file.parent

    if (parent != null) {
      val parentPermissions = permissions(parent)

      if (parentPermissions != null && PosixFilePermission.OTHERS_WRITE in parentPermissions) {
        warn("Config directory '$parent' is world-writable; any local user can replace '$file'.")
      }
    }
  }
}
