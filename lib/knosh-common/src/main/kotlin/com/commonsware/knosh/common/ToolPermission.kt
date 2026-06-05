package com.commonsware.knosh.common

import dev.drewhamilton.poko.Poko

/**
 * A permission rule for a specific pattern within a tool.
 *
 * @property pattern the glob pattern to match against (e.g. `"*"` or a specific path)
 * @property isAllowed `true` to allow the action; `false` to deny it
 */
@Poko public class ToolPermission(public val pattern: String, public val isAllowed: Boolean)

/**
 * The parsed result of a `permission:` frontmatter block.
 *
 * @property permissions per-tool permission rules, keyed by tool name; each list is ordered by evaluation priority
 * @property externalDirectories allowed/denied directory patterns, keyed by expanded path pattern; `true` = allow,
 *   `false` = deny
 */
@Poko
public class PermissionsSpec(
  public val permissions: Map<String, List<ToolPermission>>,
  public val externalDirectories: Map<String, Boolean>,
)

/**
 * Thrown when a `permission:` block in Markdown frontmatter cannot be parsed.
 *
 * @param message description of the parse error
 */
public class PermissionsParseException(message: String) : Exception(message)

/**
 * Thrown when a tool invocation is blocked by a permission rule.
 *
 * Raised by [checkToolPermissions] in place of a direct Koog `fail()` call so that the enforcement functions can live
 * in `:lib:knosh-common` without depending on Koog. Callers in Koog-aware modules (e.g. `PermissionCheckDecorator`)
 * catch this and delegate to Koog's `fail()`.
 *
 * @param message description of the permission violation
 */
public class PermissionCheckException(message: String) : Exception(message)
