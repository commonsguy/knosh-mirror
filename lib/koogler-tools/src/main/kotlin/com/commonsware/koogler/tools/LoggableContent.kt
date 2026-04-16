package com.commonsware.koogler.tools

/**
 * Implemented by tool argument and result types that contain fields which may hold large amounts of text (e.g. file
 * content, edit strings). Provides a log-safe string representation that can optionally redact long fields.
 */
public interface LoggableContent {
  /**
   * Returns a string representation suitable for logging.
   *
   * @param truncateLongFields when `true`, fields that typically hold large amounts of text are replaced with
   *   `<redacted: N chars>` where N is the character count; when `false`, the full `toString()` value is returned
   * @return a log-safe string representation of this object
   */
  public fun logContent(truncateLongFields: Boolean): String
}
