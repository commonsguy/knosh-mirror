package com.commonsware.knosh.tools

import ai.koog.agents.core.tools.SimpleTool
import ai.koog.agents.core.tools.Tool
import ai.koog.agents.core.tools.annotations.LLMDescription
import ai.koog.agents.core.tools.validate
import ai.koog.serialization.typeToken
import com.fleeksoft.ksoup.Ksoup
import com.mltheuser.khtmlmarkdown.KHtmlToMarkdown
import dev.drewhamilton.poko.Poko
import io.ktor.client.HttpClient
import io.ktor.client.plugins.timeout
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsChannel
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.URLBuilder
import io.ktor.http.isSuccess
import io.ktor.http.takeFrom
import io.ktor.utils.io.readAvailable
import kotlinx.serialization.Serializable
import okio.Buffer

private const val BYTES_PER_KB = 1024
private const val BYTES_PER_MB = 1024 * 1024
private const val RAW_READ_CAP_BYTES = 5 * BYTES_PER_MB
private const val RAW_READ_CAP_MB = RAW_READ_CAP_BYTES / BYTES_PER_MB
private const val DEFAULT_MAX_RESPONSE_BYTES = 128 * BYTES_PER_KB
private const val DEFAULT_TIMEOUT_SECONDS = 30
private const val MAX_TIMEOUT_SECONDS = 120
private const val BODY_READ_BUFFER_SIZE = 8192
private const val MILLIS_PER_SECOND = 1000L
private const val CF_MITIGATED_HEADER = "cf-mitigated"
private const val UTF8_CONTINUATION_MASK = 0xC0
private const val UTF8_CONTINUATION_PREFIX = 0x80

// Hop cap for the manual redirect loop in WebFetchTool.execute (SSRF guard, sketch §5/§9): a small
// round number that permits ordinary redirect chains (auth gateways, URL shorteners) while bounding
// worst-case per-request guard/fetch work.
private const val MAX_REDIRECT_HOPS = 5
private const val PRIMARY_USER_AGENT =
  "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) " +
    "AppleWebKit/537.36 (KHTML, like Gecko) Chrome/128.0.0.0 Safari/537.36"
private val STRIP_TAGS = setOf("script", "style", "noscript", "iframe", "object", "embed")
private val STRIP_SELECTOR = STRIP_TAGS.joinToString(", ")
private val VALID_FORMATS = setOf("markdown", "html", "text")
private val REDIRECT_STATUSES =
  setOf(
    HttpStatusCode.MovedPermanently,
    HttpStatusCode.Found,
    HttpStatusCode.SeeOther,
    HttpStatusCode.TemporaryRedirect,
    HttpStatusCode.PermanentRedirect,
  )

// Raw string is exempt from MaxLineLength per project Detekt config (excludeRawStrings: true)
private fun describeWebFetch(maxResponseBytes: Int): String =
  """
  You MUST use this tool to fetch content from URLs. You do not have access to a shell, Bash, curl, wget, or any command-line tools — do not guess the content of web pages.

  Usage:
  - url must start with http:// or https://
  - format: "markdown" (default) converts HTML to Markdown; "html" returns raw HTML; "text" returns plain text
  - Images are not supported and will return an error
  - The returned content is truncated to about ${maxResponseBytes / BYTES_PER_KB} KB ($maxResponseBytes bytes) with a note appended when it is longer
  - Timeout is configurable from 1 to 120 seconds (default 30)
  """
    .trimIndent()

/**
 * Tool that fetches a URL and returns its content as markdown, plain text, or raw HTML.
 *
 * The returned content is capped at [maxResponseBytes] UTF-8 bytes (after any HTML-to-Markdown/text conversion); longer
 * content is truncated and a note is appended. A separate internal 5 MB cap bounds how many raw bytes are read from the
 * network and backs the over-size Content-Length pre-check. Every requested URL — and every subsequent redirect hop, up
 * to [MAX_REDIRECT_HOPS] — is checked against [guard] before any network request for it is made; a refused URL or hop
 * never reaches [client], and a chain that exceeds the hop cap fails with `"Error: too many redirects"`.
 *
 * @param client the HTTP client used to perform fetches
 * @param maxResponseBytes the maximum number of UTF-8 bytes of returned content before truncation; defaults to 131072
 *   (128 KB), which is roughly 32K tokens for a typical LLM tokenizer
 * @param guard the SSRF egress guard consulted before each request; defaults to [WebFetchGuard.PERMISSIVE], which
 *   allows any host including internal addresses
 */
public class WebFetchTool
internal constructor(
  private val client: HttpClient,
  private val maxResponseBytes: Int = DEFAULT_MAX_RESPONSE_BYTES,
  private val guard: WebFetchGuard = WebFetchGuard.PERMISSIVE,
) :
  SimpleTool<WebFetchTool.Args>(
    argsType = typeToken<Args>(),
    name = "web-fetch",
    description = describeWebFetch(maxResponseBytes),
  ),
  LimitConfigurable {

  /**
   * Creates a [WebFetchTool] with no SSRF policy applied: any host, including internal and loopback addresses, is
   * reachable. Callers that need SSRF protection should use [WebFetchTool.withConfig] instead.
   *
   * @param client the HTTP client used to perform fetches
   * @param maxResponseBytes the maximum number of UTF-8 bytes of returned content before truncation; defaults to 131072
   *   (128 KB), which is roughly 32K tokens for a typical LLM tokenizer
   */
  public constructor(
    client: HttpClient,
    maxResponseBytes: Int = DEFAULT_MAX_RESPONSE_BYTES,
  ) : this(client, maxResponseBytes, WebFetchGuard.PERMISSIVE)

  private val fallbackUserAgent = "knosh-$KNOSH_VERSION"

  /**
   * Arguments for [WebFetchTool].
   *
   * @property url the URL to fetch; must start with `http://` or `https://`
   * @property format the output format: `markdown`, `html`, or `text`; defaults to `markdown`
   * @property timeout the request timeout in seconds (1–120, default 30)
   */
  @Serializable
  @Poko
  public class Args(
    @property:LLMDescription("REQUIRED. The URL to fetch. Must start with http:// or https://.") public val url: String,
    @property:LLMDescription(
      "OPTIONAL. Output format: 'markdown' (default) converts HTML to Markdown, " +
        "'html' returns raw HTML, 'text' returns plain text stripped of markup."
    )
    public val format: String = "markdown",
    @property:LLMDescription("OPTIONAL. Timeout in seconds (1-120). Defaults to 30.")
    public val timeout: Int = DEFAULT_TIMEOUT_SECONDS,
  )

  override fun withLimits(limits: ToolLimits): Tool<*, *> = WebFetchTool(client, limits.webFetchMaxBytes, guard)

  /**
   * Fetches the given URL and returns its content in the requested format, truncated to [maxResponseBytes] UTF-8 bytes.
   *
   * @param args the URL, format, and timeout for this request
   * @return the fetched content, or an error message string if the request failed
   */
  override suspend fun execute(args: Args): String {
    validate(args.url.startsWith("http://") || args.url.startsWith("https://")) {
      "url must start with http:// or https://"
    }
    validate(args.format in VALID_FORMATS) { "format must be one of: markdown, html, text" }

    val timeoutSeconds =
      if (args.timeout == 0) DEFAULT_TIMEOUT_SECONDS else args.timeout.coerceIn(1, MAX_TIMEOUT_SECONDS)
    val acceptHeader =
      if (args.format == "text") {
        "text/plain,text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8"
      } else {
        "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8"
      }
    val outcome = fetchFollowingRedirects(args.url, acceptHeader, timeoutSeconds)

    val response =
      when (outcome) {
        is FetchOutcome.Refused -> return outcome.message
        is FetchOutcome.Fetched -> outcome.response
      }

    val contentType = response.headers[HttpHeaders.ContentType].orEmpty()
    val contentLength = response.headers[HttpHeaders.ContentLength]?.toLongOrNull()
    val error = checkResponse(response, contentType, contentLength)

    if (error != null) return error

    val bodyBytes = readBodyBytes(response)
    val body = String(bodyBytes, Charsets.UTF_8)
    val content = if (contentType.contains("text/html")) processHtml(body, args.format) else body

    return capContent(content)
  }

  /**
   * Result of [fetchFollowingRedirects]: either a terminal (non-redirect) [HttpResponse], or a message explaining why
   * the fetch was refused by [guard] or aborted for exceeding [MAX_REDIRECT_HOPS].
   */
  private sealed class FetchOutcome {
    data class Fetched(val response: HttpResponse) : FetchOutcome()

    data class Refused(val message: String) : FetchOutcome()
  }

  /**
   * Fetches [startUrl], following HTTP redirects (301/302/303/307/308) manually up to [MAX_REDIRECT_HOPS] hops. Every
   * URL — the original and every redirect target — is checked against [guard] before it is requested. The
   * Cloudflare-mitigated fallback-user-agent retry runs on every hop, inside this same guarded loop.
   *
   * @param startUrl the initially requested URL
   * @param acceptHeader the `Accept` header value for every request in the chain
   * @param timeoutSeconds the per-request timeout in seconds
   * @return a [FetchOutcome.Fetched] wrapping the final non-redirect response, or a [FetchOutcome.Refused] describing
   *   why the fetch stopped
   */
  private suspend fun fetchFollowingRedirects(
    startUrl: String,
    acceptHeader: String,
    timeoutSeconds: Int,
  ): FetchOutcome {
    var currentUrl = startUrl
    var hop = 0

    while (true) {
      val guardError = guard.check(currentUrl)

      if (guardError != null) return FetchOutcome.Refused(guardError)

      var response = fetchOnce(currentUrl, PRIMARY_USER_AGENT, acceptHeader, timeoutSeconds)

      if (response.status == HttpStatusCode.Forbidden && CF_MITIGATED_HEADER in response.headers) {
        response = fetchOnce(currentUrl, fallbackUserAgent, acceptHeader, timeoutSeconds)
      }

      val location = response.headers[HttpHeaders.Location]

      if (response.status !in REDIRECT_STATUSES || location == null) return FetchOutcome.Fetched(response)

      if (hop >= MAX_REDIRECT_HOPS) return FetchOutcome.Refused("Error: too many redirects")

      currentUrl = resolveRedirectTarget(currentUrl, location)
      hop++
    }
  }

  private fun resolveRedirectTarget(currentUrl: String, location: String): String =
    URLBuilder(currentUrl).apply { parameters.clear() }.takeFrom(location).buildString()

  private fun capContent(content: String): String {
    val bytes = content.toByteArray(Charsets.UTF_8)

    if (bytes.size <= maxResponseBytes) return content

    var end = maxResponseBytes

    while (end > 0 && (bytes[end].toInt() and UTF8_CONTINUATION_MASK) == UTF8_CONTINUATION_PREFIX) {
      end--
    }

    val truncated = String(bytes, 0, end, Charsets.UTF_8)

    return "$truncated\n\n(Response truncated to $maxResponseBytes bytes / ~${maxResponseBytes / BYTES_PER_KB} KB)"
  }

  private fun checkResponse(response: HttpResponse, contentType: String, contentLength: Long?): String? =
    when {
      !response.status.isSuccess() -> "Error: HTTP ${response.status.value} ${response.status.description}"
      contentType.startsWith("image/") -> "Error: Image content is not supported"
      contentLength != null && contentLength > RAW_READ_CAP_BYTES ->
        "Error: Response too large: $contentLength bytes (limit is $RAW_READ_CAP_MB MB)"
      else -> null
    }

  @Suppress("RedundantSuspendModifier") // suspend inline functions not recognized as suspension points until Detekt 2.x
  private suspend fun fetchOnce(
    url: String,
    userAgent: String,
    acceptHeader: String,
    timeoutSeconds: Int,
  ): HttpResponse =
    client.get(url) {
      timeout { requestTimeoutMillis = timeoutSeconds * MILLIS_PER_SECOND }
      header(HttpHeaders.UserAgent, userAgent)
      header(HttpHeaders.Accept, acceptHeader)
    }

  @Suppress("RedundantSuspendModifier") // suspend inline functions not recognized as suspension points until Detekt 2.x
  private suspend fun readBodyBytes(response: HttpResponse): ByteArray {
    val out = Buffer()
    val buf = ByteArray(BODY_READ_BUFFER_SIZE)
    var totalRead = 0
    val channel = response.bodyAsChannel()

    while (totalRead < RAW_READ_CAP_BYTES) {
      val read = channel.readAvailable(buf, 0, minOf(buf.size, RAW_READ_CAP_BYTES - totalRead))
      if (read < 0) break
      out.write(buf, 0, read)
      totalRead += read
    }

    return out.readByteArray()
  }

  private fun processHtml(body: String, format: String): String {
    if (format == "html") return body

    val doc = Ksoup.parse(body)

    doc.select(STRIP_SELECTOR).remove()

    return if (format == "markdown") KHtmlToMarkdown.Builder().build().convert(doc.html()) else doc.body().text()
  }

  public companion object {
    /**
     * Creates a [WebFetchTool] whose requests are checked against the SSRF policy in [config].
     *
     * @param client the HTTP client used to perform fetches
     * @param config the SSRF egress policy applied to every requested URL
     * @param maxResponseBytes the maximum number of UTF-8 bytes of returned content before truncation; defaults to
     *   131072 (128 KB), which is roughly 32K tokens for a typical LLM tokenizer
     * @return a [WebFetchTool] configured with a guard built from [config]
     */
    public fun withConfig(
      client: HttpClient,
      config: WebFetchConfig,
      maxResponseBytes: Int = DEFAULT_MAX_RESPONSE_BYTES,
    ): WebFetchTool = WebFetchTool(client, maxResponseBytes, WebFetchGuard.from(config))
  }
}
