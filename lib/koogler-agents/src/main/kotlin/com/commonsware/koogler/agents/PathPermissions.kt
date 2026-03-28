package com.commonsware.koogler.agents

// Length of "$HOME" prefix — used to strip it and replace with the real home directory.
private const val HOME_VAR_LENGTH = 5

private val userHome: String = System.getProperty("user.home")

internal fun expandHome(path: String): String =
  when {
    path == "~" -> userHome
    path.startsWith("~/") -> userHome + path.substring(1)
    path == $$"$HOME" -> userHome
    path.startsWith($$"$HOME/") -> userHome + path.substring(HOME_VAR_LENGTH)
    else -> path
  }

/**
 * Returns `true` if [receivedPath] is permitted under the agent's [externalDirectories] rules.
 *
 * Relative paths are always allowed. For absolute paths, `~` and `$HOME` in [receivedPath] are expanded to the real
 * home directory before matching. Patterns in [externalDirectories] are expected to be pre-expanded (see [expandHome]).
 *
 * Deny wins: if any matching rule denies the path, `false` is returned immediately. If at least one matching rule
 * allows the path (and none deny it), `true` is returned. If no rule matches, `false` is returned.
 *
 * @param receivedPath the path received by the tool call
 * @param externalDirectories the pre-expanded permission map from [AgentConfig.externalDirectories]
 */
public fun isPathAllowed(receivedPath: String, externalDirectories: Map<String, Boolean>): Boolean {
  val looksAbsolute = receivedPath.startsWith("/") || receivedPath.startsWith("~") || receivedPath.startsWith("\$HOME")

  if (!looksAbsolute) return true

  return checkDirectoryRules(expandHome(receivedPath), externalDirectories)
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

private fun globToRegex(pattern: String): Regex {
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
