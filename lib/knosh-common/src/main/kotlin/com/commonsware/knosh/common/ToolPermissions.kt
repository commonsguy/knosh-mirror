package com.commonsware.knosh.common

import okio.Path
import okio.Path.Companion.toPath

/**
 * Checks per-tool permission rules from [permissions] for [toolName] against [paths].
 *
 * If [toolName] is absent from [permissions], the tool is allowed by default. Otherwise the rules are evaluated as
 * follows:
 *
 * When [paths] is empty (the tool carries no filesystem paths), there must be exactly one [ToolPermission] with a
 * `pattern` of `"*"`. Any other configuration is treated as a configuration error. The tool is allowed or denied
 * according to [ToolPermission.isAllowed].
 *
 * When [paths] is non-empty, each path is resolved against [workingDir]/[userHome] (see [resolveAndNormalize]) and
 * evaluated against the rules in order, each of whose patterns is likewise resolved (see [resolvePermissionPattern]).
 * The **last** [ToolPermission] whose resolved pattern matches the resolved path determines the outcome. If no rule
 * matches a path, that is a configuration error (the user omitted a `"*"` base rule).
 *
 * Throws [PermissionCheckException] if the tool is not permitted or if the configuration is invalid.
 *
 * @param toolName the tool whose permissions are being checked
 * @param paths the filesystem paths, as received from the tool call, to check
 * @param permissions the configured per-tool permission rules
 * @param workingDir the working directory that relative patterns and received paths resolve against
 * @param userHome the home directory used to expand `~`/`$HOME` in patterns and received paths
 */
public fun checkToolPermissions(
  toolName: String,
  paths: List<String>,
  permissions: Map<String, List<ToolPermission>>,
  workingDir: Path = System.getProperty("user.dir").toPath(),
  userHome: Path = System.getProperty("user.home").toPath(),
) {
  val rules = permissions[toolName] ?: return

  if (paths.isEmpty()) {
    checkNoPathToolPermissions(toolName, rules)
  } else {
    for (path in paths) {
      checkPathToolPermission(toolName, path, rules, workingDir, userHome)
    }
  }
}

private fun fail(message: String): Nothing = throw PermissionCheckException(message)

private fun checkNoPathToolPermissions(toolName: String, rules: List<ToolPermission>) {
  if (rules.size != 1) {
    fail(
      "Tool '$toolName': permission configuration error — expected exactly one rule with pattern " +
        "\"*\" for a tool with no filesystem paths, but found ${rules.size} rules: " +
        rules.joinToString { "\"${it.pattern}\"" }
    )
  }

  val rule = rules.single()

  if (rule.pattern != "*") {
    fail(
      "Tool '$toolName': permission configuration error — expected a single rule with pattern " +
        "\"*\" for a tool with no filesystem paths, but found pattern \"${rule.pattern}\""
    )
  }

  if (!rule.isAllowed) {
    fail("Tool '$toolName' is not permitted (blocked by rule: pattern=\"${rule.pattern}\")")
  }
}

private fun checkPathToolPermission(
  toolName: String,
  path: String,
  rules: List<ToolPermission>,
  workingDir: Path,
  userHome: Path,
) {
  val resolvedPath = resolveAndNormalize(path, workingDir, userHome).toString()
  val matchingRule = rules.lastOrNull {
    globToRegex(resolvePermissionPattern(it.pattern, workingDir, userHome)).matches(resolvedPath)
  }

  if (matchingRule == null) {
    fail(
      "Tool '$toolName': permission configuration error — no rule matched path \"$resolvedPath\"; " +
        "add a \"*\" base rule to cover unmatched paths"
    )
  }

  if (!matchingRule.isAllowed) {
    fail(
      "Tool '$toolName' is not permitted for path \"$resolvedPath\" " +
        "(blocked by rule: pattern=\"${matchingRule.pattern}\")"
    )
  }
}
