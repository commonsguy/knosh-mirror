package com.commonsware.knosh.app.subcommands

import com.commonsware.knosh.api.McpListing
import com.commonsware.knosh.api.McpServerSummary
import com.github.ajalt.clikt.command.test
import de.infix.testBalloon.framework.core.testSuite
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain

internal fun testListMcp(listing: McpListing): ListMcp = ListMcp(executor = { listing })

val ListMcpCommandTest by testSuite {
  test("list-mcp --help exits with code 0") {
    val result = ListMcp().test("--help")

    result.statusCode shouldBe 0
  }

  test("list-mcp exits with code 0") {
    val result = testListMcp(McpListing(emptyList())).test("")

    result.statusCode shouldBe 0
  }

  test("list-mcp shows no-servers message when empty") {
    val result = testListMcp(McpListing(emptyList())).test("")

    result.output shouldContain "No MCP servers"
  }

  test("list-mcp prints server name and command") {
    val listing =
      McpListing(
        listOf(
          McpServerSummary(
            name = "my-server",
            type = "local",
            command = listOf("bun", "x", "my-mcp"),
            enabled = true,
            environmentCount = 0,
            timeout = null,
          )
        )
      )
    val result = testListMcp(listing).test("")

    result.output shouldContain "my-server"
    result.output shouldContain "bun x my-mcp"
  }

  test("list-mcp annotates a disabled server") {
    val listing =
      McpListing(
        listOf(
          McpServerSummary(
            name = "disabled-server",
            type = "local",
            command = listOf("bun"),
            enabled = false,
            environmentCount = 0,
            timeout = null,
          )
        )
      )
    val result = testListMcp(listing).test("")

    result.output shouldContain "disabled"
  }

  test("list-mcp renders environment as a count, not values") {
    val listing =
      McpListing(
        listOf(
          McpServerSummary(
            name = "my-server",
            type = "local",
            command = listOf("bun"),
            enabled = true,
            environmentCount = 2,
            timeout = null,
          )
        )
      )
    val result = testListMcp(listing).test("")

    result.output shouldContain "2"
    result.output shouldNotContain "FOO"
  }

  test("list-mcp shows timeout only when set") {
    val withTimeout =
      McpListing(
        listOf(
          McpServerSummary(
            name = "my-server",
            type = "local",
            command = listOf("bun"),
            enabled = true,
            environmentCount = 0,
            timeout = 30,
          )
        )
      )
    val withoutTimeout =
      McpListing(
        listOf(
          McpServerSummary(
            name = "my-server",
            type = "local",
            command = listOf("bun"),
            enabled = true,
            environmentCount = 0,
            timeout = null,
          )
        )
      )

    val withResult = testListMcp(withTimeout).test("")
    val withoutResult = testListMcp(withoutTimeout).test("")

    withResult.output shouldContain "30"
    withoutResult.output shouldNotContain "timeout"
  }

  test("list-mcp sorts servers by name") {
    val listing =
      McpListing(
        listOf(
          McpServerSummary(
            name = "zzz-server",
            type = "local",
            command = listOf("bun"),
            enabled = true,
            environmentCount = 0,
            timeout = null,
          ),
          McpServerSummary(
            name = "aaa-server",
            type = "local",
            command = listOf("bun"),
            enabled = true,
            environmentCount = 0,
            timeout = null,
          ),
        )
      )
    val result = testListMcp(listing).test("")

    val aaaIdx = result.output.indexOf("aaa-server")
    val zzzIdx = result.output.indexOf("zzz-server")
    aaaIdx shouldBe (aaaIdx.coerceAtMost(zzzIdx))
  }

  test("list-mcp executes the provided executor function") {
    var executorCalled = false

    ListMcp(
        executor = {
          executorCalled = true
          McpListing(emptyList())
        }
      )
      .test("")

    executorCalled shouldBe true
  }

  test("list-mcp default executor returns a listing") {
    val result = ListMcp().test("")

    result.statusCode shouldBe 0
  }
}
