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
import io.ktor.utils.io.ByteReadChannel

val WebFetchToolLimitTest by testSuite {
  fun makeTool(content: String, maxResponseBytes: Int): WebFetchTool {
    val client =
      HttpClient(
        MockEngine {
          respond(content, HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "text/html; charset=utf-8"))
        }
      )

    return WebFetchTool(client, maxResponseBytes = maxResponseBytes)
  }

  test("a custom maxResponseBytes truncates the returned content with a note") {
    val body = "<p>" + "A".repeat(1000) + "</p>"
    val tool = makeTool(body, maxResponseBytes = 100)

    val result = tool.execute(WebFetchTool.Args(url = "https://example.com", format = "markdown", timeout = 30))

    result shouldContain "Response truncated to 100 bytes"
    (result.length <= 200) shouldBe true
  }

  test("content within the cap is returned without a truncation note") {
    val tool = makeTool("<p>short</p>", maxResponseBytes = 100)

    val result = tool.execute(WebFetchTool.Args(url = "https://example.com", format = "markdown", timeout = 30))

    result shouldContain "short"
    result shouldNotContain "Response truncated"
  }

  test("cap boundary inside a multi-byte UTF-8 sequence walks back to avoid splitting characters") {
    // "€X": € is 3 UTF-8 bytes [0xE2, 0x82, 0xAC], X is [0x58]. maxResponseBytes=1 → end=1,
    // bytes[1]=0x82 is a continuation byte (and 0xC0 == 0x80), so end decrements to 0,
    // then 0 > 0 is false and the loop exits cleanly without splitting the sequence.
    val content = "€X"
    val client =
      HttpClient(
        MockEngine {
          respond(
            content = ByteReadChannel(content.toByteArray(Charsets.UTF_8)),
            status = HttpStatusCode.OK,
            headers = headersOf(HttpHeaders.ContentType, "text/plain"),
          )
        }
      )
    val tool = WebFetchTool(client, maxResponseBytes = 1)

    val result = tool.execute(WebFetchTool.Args(url = "https://example.com", format = "text", timeout = 30))

    result shouldContain "Response truncated to 1 bytes"
  }
}
