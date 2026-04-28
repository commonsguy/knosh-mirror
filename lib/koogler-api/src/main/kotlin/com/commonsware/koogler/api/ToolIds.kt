package com.commonsware.koogler.api

/**
 * The IDs of read-only tools: tools that read from the filesystem or network but never create, modify, or delete
 * content, in alphabetical order.
 *
 * Use [allToolIds] for the complete set. Keep this list in sync with the tools instantiated in
 * `com.commonsware.koogler.agents.KooglerToolSet` whenever tools are added or removed.
 */
public val readOnlyToolIds: List<String> =
  listOf("file-info", "get-working-directory", "glob", "grep", "list-directory-tree", "text-read", "web-fetch")

/**
 * The IDs of write-capable tools: tools that can create, modify, or delete content on the filesystem, in alphabetical
 * order.
 *
 * Use [allToolIds] for the complete set. Keep this list in sync with the tools instantiated in
 * `com.commonsware.koogler.agents.KooglerToolSet` whenever tools are added or removed.
 */
public val writeCapableToolIds: List<String> =
  listOf("create-directory", "delete-file", "move-content", "text-edit", "text-write")

/**
 * The IDs of all tools registered by Koogler, in alphabetical order.
 *
 * Derived as the sorted union of [readOnlyToolIds] and [writeCapableToolIds].
 */
public val allToolIds: List<String> = (readOnlyToolIds + writeCapableToolIds).sorted()
