package com.commonsware.koogler.agents

import ai.koog.agents.core.tools.fail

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
 * When [paths] is non-empty, each path is evaluated against the rules in order. The **last** [ToolPermission] whose
 * [ToolPermission.pattern] matches the path determines the outcome. If no rule matches a path, that is a configuration
 * error (the user omitted a `"*"` base rule).
 *
 * Throws [ai.koog.agents.core.tools.ToolException.ValidationFailure] (via [fail]) if the tool is not permitted or if
 * the configuration is invalid.
 */
internal fun checkToolPermissions(
  toolName: String,
  paths: List<String>,
  permissions: Map<String, List<ToolPermission>>,
) {
  val rules = permissions[toolName] ?: return

  if (paths.isEmpty()) {
    checkNoPathToolPermissions(toolName, rules)
  } else {
    for (path in paths) {
      checkPathToolPermission(toolName, path, rules)
    }
  }
}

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

private fun checkPathToolPermission(toolName: String, path: String, rules: List<ToolPermission>) {
  val matchingRule = rules.lastOrNull { globToRegex(it.pattern).matches(path) }

  if (matchingRule == null) {
    fail(
      "Tool '$toolName': permission configuration error — no rule matched path \"$path\"; " +
        "add a \"*\" base rule to cover unmatched paths"
    )
  }

  if (!matchingRule.isAllowed) {
    fail(
      "Tool '$toolName' is not permitted for path \"$path\" " + "(blocked by rule: pattern=\"${matchingRule.pattern}\")"
    )
  }
}
