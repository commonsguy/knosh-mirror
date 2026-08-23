package com.commonsware.knosh.agents

import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

private val oneLevelMergedKeys = setOf("mcp", "toolLimits", "webFetch")
private const val MCP_KEY = "mcp"
private const val ENABLED_FIELD = "enabled"

/**
 * Merges a global and a local Knosh config's top-level JSON entries, one level below [oneLevelMergedKeys], before
 * decoding into [KnoshConfig].
 *
 * Every key outside [oneLevelMergedKeys], and any occurrence of a key in that set where either side is not a JSON
 * object, resolves by local replacing global — the same rule the top-level merge has always used. For `mcp`, `local`
 * and `global` entries are unioned per server handle via [mergeMcpEntries]; for `toolLimits` and `webFetch`, the two
 * objects are unioned field by field with `local` winning on collisions.
 *
 * @param global the global config file's parsed top-level entries
 * @param local the local config file's parsed top-level entries
 * @return the merged top-level entries, ready to decode into [KnoshConfig]
 * @throws KnoshConfigException if the merged `mcp` object contains a server entry whose only field is `enabled` and
 *   that field has no corresponding definition to overlay in the other config file
 */
internal fun mergeConfigEntries(
  global: Map<String, JsonElement>,
  local: Map<String, JsonElement>,
): Map<String, JsonElement> {
  val merged = global.toMutableMap()

  for ((key, localValue) in local) {
    val globalValue = global[key]

    merged[key] = mergeEntry(key, globalValue, localValue)
  }

  return merged
}

private fun mergeEntry(key: String, globalValue: JsonElement?, localValue: JsonElement): JsonElement {
  if (key !in oneLevelMergedKeys || globalValue !is JsonObject || localValue !is JsonObject) return localValue

  return if (key == MCP_KEY) mergeMcpEntries(globalValue, localValue) else JsonObject(globalValue + localValue)
}

/**
 * Unions two `mcp` objects by server handle, per §3 of the config-merge design.
 *
 * A handle present in only one object survives unchanged. A handle present in both is replaced wholesale by the local
 * entry, unless the local entry's field set is exactly `{"enabled"}`, in which case it overlays the global entry's
 * definition fields with the local `enabled` value. [checkNoDefinitionLessEntries] then rejects any resulting entry
 * that is `enabled`-only, since that can only mean an overlay found nothing to overlay.
 */
private fun mergeMcpEntries(global: JsonObject, local: JsonObject): JsonObject {
  val merged = global.toMutableMap()

  for ((handle, localEntry) in local) {
    val globalEntry = global[handle]

    merged[handle] = mergeMcpEntry(globalEntry, localEntry)
  }

  return JsonObject(merged).also { checkNoDefinitionLessEntries(it) }
}

private fun mergeMcpEntry(globalEntry: JsonElement?, localEntry: JsonElement): JsonElement {
  if (globalEntry !is JsonObject || localEntry !is JsonObject || localEntry.keys != setOf(ENABLED_FIELD)) {
    return localEntry
  }

  return JsonObject(globalEntry + localEntry)
}

private fun checkNoDefinitionLessEntries(mcp: JsonObject) {
  val definitionLessHandle =
    mcp.entries.firstOrNull { (_, entry) -> entry is JsonObject && entry.keys == setOf(ENABLED_FIELD) }?.key

  if (definitionLessHandle != null) {
    throw KnoshConfigException(
      "MCP server '$definitionLessHandle' sets only `enabled` and has no definition. An `enabled`-only entry can " +
        "only overlay a server declared in the other config file, and no other declaration of " +
        "'$definitionLessHandle' was found. Give '$definitionLessHandle' a full definition, or check the name for " +
        "a typo."
    )
  }
}
