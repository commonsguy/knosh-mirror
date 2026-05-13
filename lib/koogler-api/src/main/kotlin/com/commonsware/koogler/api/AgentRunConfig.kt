package com.commonsware.koogler.api

import dev.drewhamilton.poko.Poko

/**
 * Configuration for a single [KooglerApi.runPrompt] invocation.
 *
 * @property logFullPrompts when `true`, prompt input and response are logged in full without truncation; defaults to
 *   `false`
 * @property logFullToolCalls when `true`, tool arguments and results are logged without redaction; defaults to `false`
 * @property maxIterations the maximum number of LLM iterations the agent may perform; defaults to 50
 * @property retryPolicy the retry policy to apply when a transient (non-Koogler) exception escapes the agent; defaults
 *   to no retries
 * @property allowedToolIds when `null` (the default), all tools permitted by the agent's configuration are available;
 *   when an empty list, no tools are made available regardless of agent configuration; when non-empty, only the listed
 *   tool IDs are offered to the agent — as an additional gate on top of the agent's own permission rules
 * @property temperature sampling temperature override in [0.0, 2.0]; when `null` (the default), the agent configuration
 *   file's temperature value is used; when provided, takes precedence over the agent config value
 */
@Poko
public class AgentRunConfig(
  public val logFullPrompts: Boolean = false,
  public val logFullToolCalls: Boolean = false,
  public val maxIterations: Int = 50,
  public val retryPolicy: RetryPolicy = RetryPolicy(),
  public val allowedToolIds: List<String>? = null,
  public val temperature: Double? = null,
)
