package com.commonsware.koogler.api

import dev.drewhamilton.poko.Poko

/**
 * Configuration for the retry behaviour of [KooglerApi.runPrompt].
 *
 * @property maxRetries the number of retry attempts after the initial failure; 0 means no retries
 * @property retryDelayMs the delay in milliseconds before the first retry; for exponential backoff this is the initial
 *   delay that is doubled on each subsequent retry
 * @property exponentialBackoff when `true`, the delay doubles on each retry (exponential backoff); when `false`
 *   (default), the same [retryDelayMs] is used for every retry
 */
@Poko
public class RetryPolicy(
  public val maxRetries: Int = 0,
  public val retryDelayMs: Long = 0L,
  public val exponentialBackoff: Boolean = false,
)
