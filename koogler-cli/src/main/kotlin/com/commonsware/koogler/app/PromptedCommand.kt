package com.commonsware.koogler.app

import com.github.ajalt.clikt.command.SuspendingCliktCommand
import com.github.ajalt.clikt.parameters.options.default
import com.github.ajalt.clikt.parameters.options.flag
import com.github.ajalt.clikt.parameters.options.option
import com.github.ajalt.clikt.parameters.options.required
import com.github.ajalt.clikt.parameters.types.int
import com.github.ajalt.clikt.parameters.types.long

private const val DEFAULT_MAX_ITERATIONS = 50

/**
 * Base class for Koogler subcommands that target a specific agent and support execution tuning.
 *
 * Provides the shared `--id` and `--max-iterations` options so that all subcommands that run an agent share a
 * consistent interface.
 *
 * @param name the name of the command as it appears in help output; inferred from the class name when `null`
 */
internal abstract class PromptedCommand(name: String? = null) : SuspendingCliktCommand(name) {
  /** The ID of the agent to use. */
  val id: String by option().required()

  /**
   * The maximum number of LLM iterations the agent is allowed to perform. Defaults to 50, matching the Koog framework
   * default.
   */
  val maxIterations: Int by option("--max-iterations").int().default(DEFAULT_MAX_ITERATIONS)

  /** The maximum number of retry attempts after a transient failure. Defaults to 0 (no retries). */
  val maxRetries: Int by option("--max-retries").int().default(0)

  /**
   * The delay in milliseconds before each retry. For exponential backoff, this is the initial delay that doubles on
   * each subsequent retry. Defaults to 0.
   */
  val retryDelayMs: Long by option("--retry-delay-ms").long().default(0L)

  /**
   * When `true`, the retry delay doubles on each attempt (exponential backoff). When `false` (default), a fixed delay
   * of [retryDelayMs] is used for every retry.
   */
  val exponentialBackoff: Boolean by option("--exponential-backoff").flag(default = false)
}
