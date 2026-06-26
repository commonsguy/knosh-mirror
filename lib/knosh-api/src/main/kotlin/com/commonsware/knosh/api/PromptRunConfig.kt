package com.commonsware.knosh.api

import dev.drewhamilton.poko.Poko

/**
 * API-layer configuration for a single [KnoshApi.runPrompt] invocation.
 *
 * Holds concerns owned by the API layer rather than by agent execution: whether prompts and responses are logged in
 * full, and the retry policy applied when a transient (non-Knosh) exception escapes the agent. Agent-execution knobs
 * (iteration limit, tool allowlist, temperature, command permissions) live on
 * [com.commonsware.knosh.agents.AgentRunConfig] instead.
 *
 * @property logFullPrompts when `true`, prompt input and response are logged in full without truncation; defaults to
 *   `false`
 * @property retryPolicy the retry policy to apply when a transient (non-Knosh) exception escapes the agent; defaults to
 *   no retries
 */
@Poko
public class PromptRunConfig(
  public val logFullPrompts: Boolean = false,
  public val retryPolicy: RetryPolicy = RetryPolicy(),
)
