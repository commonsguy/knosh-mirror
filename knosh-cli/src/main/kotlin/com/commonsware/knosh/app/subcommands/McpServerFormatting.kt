package com.commonsware.knosh.app.subcommands

import com.commonsware.knosh.api.McpServerSummary

/**
 * Renders [server]'s type-specific details — a local server's command and environment-variable count, or a remote
 * server's URL and header count — as Markdown bullet lines. Header and environment-variable names and values are never
 * printed.
 */
internal fun StringBuilder.appendServerDetails(server: McpServerSummary) {
  if (server.url != null) {
    appendLine("- url: ${server.url}")
    appendLine("- headers: ${server.headerCount} header(s)")
    return
  }

  appendLine("- command: ${server.command.joinToString(" ")}")
  appendLine("- environment: ${server.environmentCount} variable(s)")
}

/**
 * Renders [server]'s effective per-agent status for [agentId] as Markdown bullet lines; a no-op when [agentId] is
 * `null`.
 */
internal fun StringBuilder.appendStatus(server: McpServerSummary, agentId: String?) {
  if (agentId == null) return

  appendLine("- status")
  appendLine("    - global: ${if (server.enabled) "enabled" else "disabled"}")
  val overrideSuffix = if (server.overridden) " (override)" else " (inherited)"
  appendLine("    - agent '$agentId': ${if (server.effectiveEnabled) "enabled" else "disabled"}$overrideSuffix")
}
