package com.commonsware.koogler.tools

/**
 * Implemented by tool [Args][ai.koog.agents.core.tools.Tool] classes that carry filesystem paths.
 *
 * Returning an empty list signals that no path checking is needed for this invocation (e.g. an optional path field that
 * was not supplied).
 */
public interface HasFilesystemPaths {
  /** Returns the filesystem paths present in these args. */
  public fun getFilesystemPaths(): List<String>
}
