package com.commonsware.koogler.app

import dev.shivathapaa.logger.core.LogEvent
import dev.shivathapaa.logger.formatters.LogEventFormatter
import java.time.Instant

/**
 * A [LogEventFormatter] decorator that prepends an ISO-8601 UTC timestamp to the output of [inner].
 *
 * The timestamp is derived from [LogEvent.timestamp] (milliseconds since epoch) and formatted as
 * `yyyy-MM-dd'T'HH:mm:ss.SSS'Z'` — for example, `2026-05-13T10:30:45.123Z`. A single space
 * separates the timestamp from the inner formatter's output.
 *
 * @param inner the formatter whose output is appended after the timestamp
 */
internal class TimestampedFormatter(private val inner: LogEventFormatter) : LogEventFormatter {
  override fun format(event: LogEvent): String =
    "${Instant.ofEpochMilli(event.timestamp)} ${inner.format(event)}"
}
