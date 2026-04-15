package com.commonsware.koogler.app

import dev.shivathapaa.logger.core.LogEvent
import dev.shivathapaa.logger.sink.LogSink

/**
 * A [LogSink] that silently discards all log events.
 *
 * Used when no log directory is configured, ensuring the logging
 * infrastructure is wired up without producing any output.
 */
internal class NoOpSink : LogSink {
  /** Discards the log event without writing it anywhere. */
  override fun emit(event: LogEvent) = Unit
}
