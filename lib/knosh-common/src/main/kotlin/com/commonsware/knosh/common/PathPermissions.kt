package com.commonsware.knosh.common

import okio.Path

private const val HOME_PREFIX = $$"$HOME"

/**
 * Expands `~` and `$HOME` prefixes in [path] to the current user's home directory.
 *
 * @param path the path string to expand
 * @param userHome the home directory to expand to; defaults to the `user.home` system property
 * @return the expanded path
 */
public fun expandHome(path: String, userHome: String = System.getProperty("user.home")): String =
  when {
    path == "~" -> userHome
    path.startsWith("~/") -> userHome + path.substring(1)
    path == HOME_PREFIX -> userHome
    path.startsWith("$HOME_PREFIX/") -> userHome + path.substring(HOME_PREFIX.length)
    else -> path
  }

/**
 * Returns `true` if [receivedPath] is permitted, by containment against [workingDir] and the [externalDirectories]
 * rules.
 *
 * [receivedPath] is resolved and normalized via [resolveAndNormalize] against [workingDir] and [userHome], so `~`,
 * `$HOME`, and `..` segments are accounted for before any decision is made. A resolved path inside [workingDir] is
 * always allowed, with no rule required. A resolved path outside [workingDir] is matched against [externalDirectories];
 * patterns there are expected to be pre-expanded (see [expandHome]).
 *
 * Deny wins: if any matching rule denies the path, `false` is returned immediately. If at least one matching rule
 * allows the path (and none deny it), `true` is returned. If no rule matches, `false` is returned.
 *
 * @param receivedPath the path received by the tool call
 * @param externalDirectories the pre-expanded permission map
 * @param workingDir the working directory that defines the always-allowed containment boundary
 * @param userHome the home directory used to expand `~`/`$HOME` in [receivedPath]
 */
public fun isPathAllowed(
  receivedPath: String,
  externalDirectories: Map<String, Boolean>,
  workingDir: Path,
  userHome: Path,
): Boolean {
  val resolved = resolveAndNormalize(receivedPath, workingDir, userHome)

  if (isWithin(resolved, workingDir)) return true

  return checkDirectoryRules(resolved.toString(), externalDirectories)
}

private fun checkDirectoryRules(expandedPath: String, externalDirectories: Map<String, Boolean>): Boolean {
  var hasAllow = false

  for ((pattern, isAllowed) in externalDirectories) {
    if (globToRegex(pattern).matches(expandedPath)) {
      if (!isAllowed) return false

      hasAllow = true
    }
  }

  return hasAllow
}

/**
 * Converts a simple glob [pattern] into a [Regex] that matches an entire string.
 *
 * Supports `*` (zero or more characters, including path separators) and `?` (exactly one character). All other
 * characters are matched literally, including regex metacharacters.
 *
 * @param pattern the glob pattern to convert
 * @return a [Regex] that matches [pattern] against a whole string via [Regex.matches]
 */
public fun globToRegex(pattern: String): Regex {
  val sb = StringBuilder()

  for (ch in pattern) {
    when (ch) {
      '*' -> sb.append(".*")
      '?' -> sb.append(".")
      else -> sb.append(Regex.escape(ch.toString()))
    }
  }

  return Regex(sb.toString())
}
