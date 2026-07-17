package com.commonsware.knosh.tools

import de.infix.testBalloon.framework.core.testSuite
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import java.net.InetAddress

private val PUBLIC_ADDRESS = InetAddress.getByAddress(byteArrayOf(93.toByte(), 184.toByte(), 216.toByte(), 34))
private val SITE_LOCAL_ADDRESS = InetAddress.getByAddress(byteArrayOf(10, 0, 0, 1))

private fun defaultMockClient(): HttpClient =
  HttpClient(
    MockEngine {
      respond("<p>ok</p>", HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "text/html; charset=utf-8"))
    }
  )

val WebFetchToolGuardTest by testSuite {
  fun makeTool(
    allowedHosts: Set<String> = emptySet(),
    allowInternalHosts: Boolean = false,
    resolve: (String) -> Array<InetAddress> = { arrayOf(PUBLIC_ADDRESS) },
    client: HttpClient = defaultMockClient(),
  ): WebFetchTool {
    val guard = WebFetchGuard(allowedHosts, allowInternalHosts, resolve)

    return WebFetchTool(client = client, guard = guard)
  }

  fun args(url: String) = WebFetchTool.Args(url = url, format = "markdown", timeout = 30)

  test("a guarded tool refuses an off-allowlist URL") {
    val tool = makeTool(allowedHosts = setOf("allowed.example.com"))

    val result = tool.execute(args("https://evil.example.com"))

    result shouldContain "Error: host 'evil.example.com' is not in the configured web-fetch allowlist"
  }

  test("a guarded tool refuses an internal-resolving URL") {
    val tool = makeTool(resolve = { arrayOf(SITE_LOCAL_ADDRESS) })

    val result = tool.execute(args("https://internal.example.com"))

    result shouldContain "Error: host 'internal.example.com' resolves to a disallowed internal address"
  }

  test("a guarded tool allows an on-allowlist public URL") {
    val tool = makeTool(allowedHosts = setOf("allowed.example.com"))

    val result = tool.execute(args("https://allowed.example.com"))

    result shouldContain "ok"
    result shouldNotContain "Error:"
  }

  test("WebFetchTool.withConfig builds a tool that enforces the given WebFetchConfig") {
    val client =
      HttpClient(
        MockEngine {
          respond("<p>ok</p>", HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "text/html; charset=utf-8"))
        }
      )
    val config = WebFetchConfig(allowedHosts = listOf("allowed.example.com"))
    val tool = WebFetchTool.withConfig(client, config)

    val refused = tool.execute(args("https://evil.example.com"))

    refused shouldContain "is not in the configured web-fetch allowlist"
  }

  test("withLimits preserves the tool's existing guard") {
    val tool = makeTool(allowedHosts = setOf("allowed.example.com"))

    val limited = tool.withLimits(ToolLimits(webFetchMaxBytes = 100)) as WebFetchTool
    val result = limited.execute(args("https://evil.example.com"))

    result shouldContain "is not in the configured web-fetch allowlist"
  }

  // ── Per-hop redirect revalidation (M3) ─────────────────────────────────────

  test("an allowlisted URL that redirects to an internal address is refused at the hop") {
    val resolve: (String) -> Array<InetAddress> = { host ->
      if (host == "internal.example.com") arrayOf(SITE_LOCAL_ADDRESS) else arrayOf(PUBLIC_ADDRESS)
    }
    val guard = WebFetchGuard(setOf("allowed.example.com", "internal.example.com"), false, resolve)
    val client =
      HttpClient(
        MockEngine { request ->
          if (request.url.host == "allowed.example.com") {
            respond("", HttpStatusCode.Found, headersOf(HttpHeaders.Location, "https://internal.example.com/"))
          } else {
            respond("<p>ok</p>", HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "text/html; charset=utf-8"))
          }
        }
      ) {
        followRedirects = false
      }
    val tool = WebFetchTool(client = client, guard = guard)

    val result = tool.execute(args("https://allowed.example.com"))

    result shouldContain "Error: host 'internal.example.com' resolves to a disallowed internal address"
  }

  test("a redirect chain that exceeds the hop cap returns too many redirects") {
    var hops = 0
    val client =
      HttpClient(
        MockEngine {
          hops++
          respond("", HttpStatusCode.Found, headersOf(HttpHeaders.Location, "https://allowed.example.com/hop$hops"))
        }
      ) {
        followRedirects = false
      }
    val tool = makeTool(client = client)

    val result = tool.execute(args("https://allowed.example.com"))

    result shouldBe "Error: too many redirects"
  }

  test("a single redirect to an allowed target still succeeds") {
    var callCount = 0
    val client =
      HttpClient(
        MockEngine {
          callCount++
          if (callCount == 1) {
            respond(
              "",
              HttpStatusCode.MovedPermanently,
              headersOf(HttpHeaders.Location, "https://allowed.example.com/final"),
            )
          } else {
            respond("<p>ok</p>", HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "text/html; charset=utf-8"))
          }
        }
      ) {
        followRedirects = false
      }
    val tool = makeTool(client = client)

    val result = tool.execute(args("https://allowed.example.com"))

    result shouldContain "ok"
    result shouldNotContain "Error:"
  }
}
