package com.commonsware.knosh.tools

import ai.koog.agents.core.tools.ToolException
import de.infix.testBalloon.framework.core.testSuite
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import io.kotest.matchers.string.shouldStartWith
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockRequestHandler
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import io.ktor.utils.io.ByteReadChannel

val WebFetchToolTest by testSuite {
  val maxResponseBytes = 5 * 1024 * 1024
  val defaultContentCapBytes = 128 * 1024

  fun makeTool(
    content: String,
    status: HttpStatusCode = HttpStatusCode.OK,
    contentType: String = "text/html; charset=utf-8",
  ): WebFetchTool {
    val client = HttpClient(MockEngine { respond(content, status, headersOf(HttpHeaders.ContentType, contentType)) })

    return WebFetchTool(client)
  }

  fun makeTool(handler: MockRequestHandler): WebFetchTool {
    val client = HttpClient(MockEngine(handler))

    return WebFetchTool(client)
  }

  fun args(url: String = "https://example.com", format: String = "markdown", timeout: Int = 30) =
    WebFetchTool.Args(url = url, format = format, timeout = timeout)

  // ── Format: markdown ────────────────────────────────────────────────────

  test("HTML response with format=markdown returns markdown without HTML tags") {
    val tool = makeTool("<h1>Hello World</h1>")

    val result = tool.execute(args(format = "markdown"))

    result shouldContain "Hello World"
    result shouldNotContain "<h1>"
  }

  // ── Format: html ─────────────────────────────────────────────────────────

  test("HTML response with format=html returns raw HTML unchanged") {
    val body = "<h1>Hello World</h1>"
    val tool = makeTool(body)

    val result = tool.execute(args(format = "html"))

    result shouldBe body
  }

  // ── Format: text ─────────────────────────────────────────────────────────

  test("HTML response with format=text returns plain text") {
    val tool = makeTool("<h1>Hello World</h1>")

    val result = tool.execute(args(format = "text"))

    result shouldBe "Hello World"
  }

  // ── Tag stripping ─────────────────────────────────────────────────────────

  test("script and style tags are stripped from text output") {
    val tool = makeTool("<html><body>Visible<script>evil()</script><style>.x{color:red}</style></body></html>")

    val result = tool.execute(args(format = "text"))

    result shouldContain "Visible"
    result shouldNotContain "evil()"
    result shouldNotContain ".x{color:red}"
  }

  test("script tags are stripped from markdown output") {
    val tool = makeTool("<html><body>Visible<script>evil()</script></body></html>")

    val result = tool.execute(args(format = "markdown"))

    result shouldContain "Visible"
    result shouldNotContain "evil()"
  }

  // ── Non-HTML content type ─────────────────────────────────────────────────

  test("non-HTML content type is returned as-is regardless of format") {
    val body = "just plain text"
    val tool = makeTool(body, contentType = "text/plain")

    val result = tool.execute(args(format = "markdown"))

    result shouldBe body
  }

  // ── Missing response headers ──────────────────────────────────────────────

  test("response with no Content-Type header returns body as-is") {
    val body = "plain body no content type"
    val tool = makeTool(handler = { respond(content = body, status = HttpStatusCode.OK, headers = headersOf()) })

    val result = tool.execute(args())

    result shouldBe body
  }

  test("response with small Content-Length header within limit returns content normally") {
    val body = "<p>small</p>"
    val tool =
      makeTool(
        handler = {
          respond(
            content = body,
            status = HttpStatusCode.OK,
            headers =
              headersOf(
                HttpHeaders.ContentType to listOf("text/html"),
                HttpHeaders.ContentLength to listOf("${body.length}"),
              ),
          )
        }
      )

    val result = tool.execute(args(format = "html"))

    result shouldBe body
  }

  // ── Input validation ──────────────────────────────────────────────────────

  test("URL without http or https prefix throws") {
    val tool = makeTool("<p>ignored</p>")

    shouldThrow<ToolException.ValidationFailure> { tool.execute(args(url = "ftp://example.com")) }
  }

  test("http:// URL is accepted and returns content") {
    val tool = makeTool("<p>hello</p>")

    val result = tool.execute(args(url = "http://example.com"))

    result shouldContain "hello"
    result shouldNotContain "Error:"
  }

  test("invalid format string throws") {
    val tool = makeTool("<p>ignored</p>")

    shouldThrow<ToolException.ValidationFailure> { tool.execute(args(format = "xml")) }
  }

  test("invalid format string throws") {
    val tool = makeTool("<p>ignored</p>")

    shouldThrow<ToolException.ValidationFailure> { tool.execute(args(format = "xml")) }
  }

  // ── Response size guards ──────────────────────────────────────────────────

  test("Content-Length header over 5 MB returns error message") {
    val largeSizeBytes = maxResponseBytes + 1
    val largeContent = ByteArray(largeSizeBytes) { 'x'.code.toByte() }
    val tool =
      makeTool(
        handler = {
          respond(
            content = ByteReadChannel(largeContent),
            status = HttpStatusCode.OK,
            headers =
              headersOf(
                HttpHeaders.ContentType to listOf("text/plain"),
                HttpHeaders.ContentLength to listOf("$largeSizeBytes"),
              ),
          )
        }
      )

    val result = tool.execute(args())

    result shouldContain "Response too large"
    result shouldContain "$largeSizeBytes"
  }

  test("body larger than the content cap is truncated with a note appended") {
    val oversizedBody = ByteArray(defaultContentCapBytes + 2) { 'x'.code.toByte() }
    val tool =
      makeTool(
        handler = {
          respond(
            content = ByteReadChannel(oversizedBody),
            status = HttpStatusCode.OK,
            headers = headersOf(HttpHeaders.ContentType, "text/plain"),
          )
        }
      )

    val result = tool.execute(args())

    result shouldContain "Response truncated to"
  }

  test("body larger than the 5 MB raw read cap stops reading at the cap before content cap applies") {
    // maxResponseBytes here is 5 * 1024 * 1024 (the raw read cap). Serving more than this
    // without a Content-Length causes the readBodyBytes while-loop to exit via the
    // totalRead >= RAW_READ_CAP_BYTES condition rather than channel depletion.
    val rawCapPlusBuffer = maxResponseBytes + 8192
    val oversizedBody = ByteArray(rawCapPlusBuffer) { 'x'.code.toByte() }
    val tool =
      makeTool(
        handler = {
          respond(
            content = ByteReadChannel(oversizedBody),
            status = HttpStatusCode.OK,
            headers = headersOf(HttpHeaders.ContentType, "text/plain"),
          )
        }
      )

    val result = tool.execute(args())

    result shouldContain "Response truncated to"
  }

  // ── Image content type ────────────────────────────────────────────────────

  test("image content type returns unsupported error") {
    val tool = makeTool(content = "", contentType = "image/png")

    val result = tool.execute(args())

    result shouldContain "Image content is not supported"
  }

  // ── Cloudflare 403 retry ──────────────────────────────────────────────────

  test("403 with cf-mitigated header retries with fallback user agent") {
    val userAgents = mutableListOf<String>()
    var callCount = 0
    val tool =
      makeTool(
        handler = { request ->
          userAgents.add(request.headers[HttpHeaders.UserAgent].orEmpty())
          callCount++
          if (callCount == 1) {
            respond(content = "", status = HttpStatusCode.Forbidden, headers = headersOf("cf-mitigated", "challenge"))
          } else {
            respond(
              content = "<p>Success</p>",
              status = HttpStatusCode.OK,
              headers = headersOf(HttpHeaders.ContentType, "text/html"),
            )
          }
        }
      )

    val result = tool.execute(args())

    callCount shouldBe 2
    userAgents[0] shouldContain "Mozilla"
    userAgents[1] shouldStartWith "knosh-"
    result shouldNotContain "Error:"
  }

  test("403 without cf-mitigated header returns non-2xx error") {
    val tool = makeTool(content = "", status = HttpStatusCode.Forbidden, contentType = "text/html")

    val result = tool.execute(args())

    result shouldContain "Error: HTTP 403"
  }

  // ── Timeout handling ──────────────────────────────────────────────────────

  test("timeout of 0 uses default timeout and call succeeds") {
    val tool = makeTool("<p>OK</p>")

    val result = tool.execute(args(timeout = 0))

    result shouldNotContain "Error:"
  }

  test("custom timeout value is accepted and call succeeds") {
    val tool = makeTool("<p>OK</p>")

    val result = tool.execute(args(timeout = 60))

    result shouldNotContain "Error:"
  }

  // ── LimitConfigurable ──────────────────────────────────────────────────────────

  test("withLimits returns a tool with the configured webFetchMaxBytes") {
    val tool = makeTool("<p>" + "a".repeat(20000) + "</p>")

    val limitedTool = tool.withLimits(ToolLimits(webFetchMaxBytes = 100))
    val result = (limitedTool as WebFetchTool).execute(args())

    result shouldContain "Response truncated to 100 bytes"
  }
}
