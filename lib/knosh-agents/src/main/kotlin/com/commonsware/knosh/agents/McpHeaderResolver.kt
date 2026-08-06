package com.commonsware.knosh.agents

private val ENV_HEADER_PATTERN = Regex("^\\{env:(.+)}$")

/**
 * Resolves `{env:NAME}` references in [headers]' values against [envLookup].
 *
 * A value exactly equal to `{env:NAME}` (whole-value match, non-empty `NAME`) resolves to the value [envLookup] returns
 * for `NAME`. Any other value — including one that merely contains `{env:...}` as a substring, or `{env:}` with an
 * empty name — passes through verbatim. Header names are never interpolated.
 *
 * @param headers the raw, uninterpolated header map
 * @param envLookup looks up an environment variable by name, returning `null` if it is unset
 * @return [headers] with `{env:NAME}` values replaced by their resolved value
 * @throws McpHeaderResolutionException if a `{env:NAME}` value's `NAME` is unset per [envLookup]
 */
internal fun resolveMcpHeaders(headers: Map<String, String>, envLookup: (String) -> String?): Map<String, String> =
  headers.mapValues { (name, value) ->
    resolveHeaderValue(name, value, envLookup)
  }

private fun resolveHeaderValue(name: String, value: String, envLookup: (String) -> String?): String {
  val variable = ENV_HEADER_PATTERN.matchEntire(value)?.groupValues?.get(1) ?: return value

  return envLookup(variable)
    ?: throw McpHeaderResolutionException("MCP header '$name' references unset environment variable '$variable'")
}

/**
 * Thrown when a `{env:NAME}` header value in [resolveMcpHeaders] names an unset environment variable.
 *
 * @param message description of the failure, naming the header and the variable
 */
internal class McpHeaderResolutionException(message: String) : KnoshException(message)
