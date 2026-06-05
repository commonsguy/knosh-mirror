package com.commonsware.knosh.functional

import ai.koog.agents.testing.tools.mockLLMAnswer
import com.commonsware.knosh.tools.WebFetchTool
import de.infix.testBalloon.framework.core.testSuite
import io.kotest.assertions.withClue
import io.kotest.matchers.collections.shouldContain
import io.ktor.client.HttpClient
import io.ktor.client.engine.cio.CIO as ClientCIO
import io.ktor.server.cio.CIO
import io.ktor.server.engine.embeddedServer
import io.ktor.server.response.respondText
import io.ktor.server.routing.get
import io.ktor.server.routing.routing

val WebFetchFunctionalTest by testSuite {
  test("agent calls web-fetch tool when asked to retrieve a URL") {
    val server =
      embeddedServer(CIO, port = 0) { routing { get("/robots.txt") { call.respondText("User-agent: *\nDisallow:") } } }
        .start(wait = false)
    val port = server.engine.resolvedConnectors().first().port
    val url = "http://localhost:$port/robots.txt"
    val fakeFs = newFakeFileSystem()
    val webFetchClient = HttpClient(ClientCIO)

    try {
      val (toolCalls, response) =
        runFunctionalTest("Fetch the content of $url", fakeFs) {
          val webFetchTool = WebFetchTool(webFetchClient)
          mockLLMToolCall(webFetchTool, WebFetchTool.Args(url = url)) onRequestContains "robots.txt"
          mockLLMAnswer("Fetched the file.").asDefaultResponse
        }

      withClue(response) { toolCalls shouldContain "web-fetch" }
    } finally {
      webFetchClient.close()
      server.stop(0, 0)
    }
  }
}
