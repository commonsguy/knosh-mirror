package com.commonsware.knosh.common

import okio.Path
import okio.Path.Companion.toPath

/**
 * Resolves [pathString] against [workingDir] and returns a normalized, absolute path.
 *
 * `~` and `$HOME` prefixes in [pathString] are expanded against [userHome] (see [expandHome]) before resolution, so
 * this is the single point of agreement between permission checks and filesystem tools on what a received path string
 * actually means. `.` and `..` segments are eagerly collapsed, including `..` segments that would otherwise escape
 * [workingDir] or [userHome].
 *
 * Note: okio 3.17.0's `Path.resolve(child, normalize = true)` silently ignores `normalize` when `child` is itself
 * absolute (it returns the absolute child un-normalized, despite its KDoc). An already-absolute [pathString] is
 * therefore normalized directly via `toPath(normalize = true)` rather than routed through [workingDir].
 *
 * @param pathString the path string to resolve, as received from a tool call
 * @param workingDir the working directory that relative paths are resolved against
 * @param userHome the home directory used to expand `~`/`$HOME` in [pathString]
 * @return the normalized, absolute [Path]
 */
public fun resolveAndNormalize(pathString: String, workingDir: Path, userHome: Path): Path {
  val expanded = expandHome(pathString, userHome.toString())

  return if (expanded.toPath(normalize = false).isAbsolute) {
    expanded.toPath(normalize = true)
  } else {
    workingDir.resolve(expanded, normalize = true)
  }
}

/**
 * Returns `true` if [path] is [root] itself or lies underneath it.
 *
 * Comparison is by path segment, not by raw string prefix, so a sibling directory whose name merely starts with
 * [root]'s name (e.g. `/work` vs. `/workother`) is not mistaken for a descendant.
 *
 * @param path the path to test
 * @param root the candidate ancestor (or equal) path
 * @return `true` if [path] is [root] or a descendant of [root]
 */
public fun isWithin(path: Path, root: Path): Boolean {
  val pathSegments = path.segments
  val rootSegments = root.segments

  if (pathSegments.size < rootSegments.size) return false

  return pathSegments.subList(0, rootSegments.size) == rootSegments
}
