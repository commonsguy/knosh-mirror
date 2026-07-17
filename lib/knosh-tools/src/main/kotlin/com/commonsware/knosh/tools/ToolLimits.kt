package com.commonsware.knosh.tools

import kotlinx.serialization.Serializable

private const val DEFAULT_GLOB_MAX_FILES = 100
private const val DEFAULT_GREP_MAX_LINE_LENGTH = 100000
private const val DEFAULT_GREP_MAX_MATCHES = 100
private const val DEFAULT_GREP_TIMEOUT_MILLIS = 5000
private const val DEFAULT_TEXT_READ_MAX_BYTES = 50 * 1024
private const val DEFAULT_WEB_FETCH_MAX_BYTES = 128 * 1024

/**
 * Configurable upper bounds on the size of tool responses, surfaced through
 * [com.commonsware.knosh.agents.KnoshConfig.toolLimits]. Every value must be greater than zero; constructing an
 * instance with a non-positive value throws [IllegalArgumentException].
 *
 * @property globMaxFiles the maximum number of files the `glob` tool returns before truncating; defaults to 100
 * @property grepMaxLineLength the maximum number of characters per line fed to the regex matcher; defaults to 100000
 * @property grepMaxMatches the maximum number of matches the `grep` tool returns before truncating; defaults to 100
 * @property grepTimeoutMillis the wall-clock time budget in milliseconds for a grep search; defaults to 5000
 * @property textReadMaxBytes the maximum number of output bytes the `text-read` tool emits; defaults to 51200 (50 KB)
 * @property webFetchMaxBytes the maximum number of UTF-8 bytes of content the `web-fetch` tool returns; defaults to
 *   131072 (128 KB, roughly 32K tokens)
 */
@Serializable
public data class ToolLimits(
  val globMaxFiles: Int = DEFAULT_GLOB_MAX_FILES,
  val grepMaxLineLength: Int = DEFAULT_GREP_MAX_LINE_LENGTH,
  val grepMaxMatches: Int = DEFAULT_GREP_MAX_MATCHES,
  val grepTimeoutMillis: Int = DEFAULT_GREP_TIMEOUT_MILLIS,
  val textReadMaxBytes: Int = DEFAULT_TEXT_READ_MAX_BYTES,
  val webFetchMaxBytes: Int = DEFAULT_WEB_FETCH_MAX_BYTES,
) {
  init {
    require(globMaxFiles > 0) { "globMaxFiles must be greater than 0, got $globMaxFiles" }
    require(grepMaxLineLength > 0) { "grepMaxLineLength must be greater than 0, got $grepMaxLineLength" }
    require(grepMaxMatches > 0) { "grepMaxMatches must be greater than 0, got $grepMaxMatches" }
    require(grepTimeoutMillis > 0) { "grepTimeoutMillis must be greater than 0, got $grepTimeoutMillis" }
    require(textReadMaxBytes > 0) { "textReadMaxBytes must be greater than 0, got $textReadMaxBytes" }
    require(webFetchMaxBytes > 0) { "webFetchMaxBytes must be greater than 0, got $webFetchMaxBytes" }
  }
}
