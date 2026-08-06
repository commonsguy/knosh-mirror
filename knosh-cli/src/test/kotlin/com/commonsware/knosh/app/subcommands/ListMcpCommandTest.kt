package com.commonsware.knosh.app.subcommands

import com.commonsware.knosh.api.McpListing
import com.commonsware.knosh.api.McpServerSummary
import com.github.ajalt.clikt.command.test
import de.infix.testBalloon.framework.core.testSuite
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain

internal fun testListMcp(listing: McpListing): ListMcp = ListMcp(executor = { _ -> listing })

val ListMcpCommandTest by testSuite {
  test("list-mcp --help exits with code 0") {
    val result = ListMcp().test("--help")

    result.statusCode shouldBe 0
  }

  test("list-mcp exits with code 0") {
    val result = testListMcp(McpListing(emptyList(), agentId = null)).test("")

    result.statusCode shouldBe 0
  }

  test("list-mcp shows no-servers message when empty") {
    val result = testListMcp(McpListing(emptyList(), agentId = null)).test("")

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
            url = null,
            headerCount = 0,
            timeout = null,
            effectiveEnabled = true,
            overridden = false,
          )
        ),
        agentId = null,
      )
    val result = testListMcp(listing).test("")

    result.output shouldContain "my-server"
    result.output shouldContain "bun x my-mcp"
  }

  test("list-mcp prints url and headers for a remote server, not command or environment") {
    val listing =
      McpListing(
        listOf(
          McpServerSummary(
            name = "remote-server",
            type = "remote",
            command = emptyList(),
            enabled = true,
            environmentCount = 0,
            url = "https://example.com/mcp",
            headerCount = 2,
            timeout = null,
            effectiveEnabled = true,
            overridden = false,
          )
        ),
        agentId = null,
      )
    val result = testListMcp(listing).test("")

    result.output shouldContain "remote-server"
    result.output shouldContain "- url: https://example.com/mcp"
    result.output shouldContain "- headers: 2 header(s)"
    result.output shouldContain "- type: remote"
    result.output shouldNotContain "- command:"
    result.output shouldNotContain "- environment:"
  }

  test("list-mcp never prints header names or values for a remote server") {
    val listing =
      McpListing(
        listOf(
          McpServerSummary(
            name = "remote-server",
            type = "remote",
            command = emptyList(),
            enabled = true,
            environmentCount = 0,
            url = "https://example.com/mcp",
            headerCount = 1,
            timeout = null,
            effectiveEnabled = true,
            overridden = false,
          )
        ),
        agentId = null,
      )
    val result = testListMcp(listing).test("")

    result.output shouldNotContain "Authorization"
    result.output shouldNotContain "Bearer"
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
            url = null,
            headerCount = 0,
            timeout = null,
            effectiveEnabled = false,
            overridden = false,
          )
        ),
        agentId = null,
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
            url = null,
            headerCount = 0,
            timeout = null,
            effectiveEnabled = true,
            overridden = false,
          )
        ),
        agentId = null,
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
            url = null,
            headerCount = 0,
            timeout = 30,
            effectiveEnabled = true,
            overridden = false,
          )
        ),
        agentId = null,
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
            url = null,
            headerCount = 0,
            timeout = null,
            effectiveEnabled = true,
            overridden = false,
          )
        ),
        agentId = null,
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
            url = null,
            headerCount = 0,
            timeout = null,
            effectiveEnabled = true,
            overridden = false,
          ),
          McpServerSummary(
            name = "aaa-server",
            type = "local",
            command = listOf("bun"),
            enabled = true,
            environmentCount = 0,
            url = null,
            headerCount = 0,
            timeout = null,
            effectiveEnabled = true,
            overridden = false,
          ),
        ),
        agentId = null,
      )
    val result = testListMcp(listing).test("")

    val aaaIdx = result.output.indexOf("aaa-server")
    val zzzIdx = result.output.indexOf("zzz-server")
    aaaIdx shouldBe (aaaIdx.coerceAtMost(zzzIdx))
  }

  test("list-mcp executes the provided executor function") {
    var executorCalled = false

    ListMcp(
        executor = { _ ->
          executorCalled = true
          McpListing(emptyList(), agentId = null)
        }
      )
      .test("")

    executorCalled shouldBe true
  }

  test("list-mcp default executor returns a listing") {
    val result = ListMcp().test("")

    result.statusCode shouldBe 0
  }

  // ── --agent and per-agent output ─────────────────────────────────────────

  test("list-mcp threads --agent into the executor") {
    var receivedAgentId: String? = null

    ListMcp(
        executor = { agentId ->
          receivedAgentId = agentId
          McpListing(emptyList(), agentId = agentId)
        }
      )
      .test("--agent reviewer")

    receivedAgentId shouldBe "reviewer"
  }

  test("list-mcp with agent context shows global, effective, and override status") {
    val listing =
      McpListing(
        listOf(
          McpServerSummary(
            name = "github",
            type = "local",
            command = listOf("gh"),
            enabled = true,
            environmentCount = 0,
            url = null,
            headerCount = 0,
            timeout = null,
            effectiveEnabled = false,
            overridden = true,
          )
        ),
        agentId = "reviewer",
      )
    val result = testListMcp(listing).test("--agent reviewer")

    result.output shouldContain "reviewer"
    result.output shouldContain "enabled"
    result.output shouldContain "disabled"
  }

  test("list-mcp with agent context shows inherited status for a non-overridden, globally-disabled server") {
    val listing =
      McpListing(
        listOf(
          McpServerSummary(
            name = "jira",
            type = "local",
            command = listOf("jira"),
            enabled = false,
            environmentCount = 0,
            url = null,
            headerCount = 0,
            timeout = null,
            effectiveEnabled = true,
            overridden = false,
          )
        ),
        agentId = "reviewer",
      )
    val result = testListMcp(listing).test("--agent reviewer")

    result.output shouldContain "global: disabled"
    result.output shouldContain "inherited"
  }

  test("list-mcp with no agent context shows global status only, no per-agent bullets") {
    val listing =
      McpListing(
        listOf(
          McpServerSummary(
            name = "github",
            type = "local",
            command = listOf("gh"),
            enabled = true,
            environmentCount = 0,
            url = null,
            headerCount = 0,
            timeout = null,
            effectiveEnabled = true,
            overridden = false,
          )
        ),
        agentId = null,
      )
    val result = testListMcp(listing).test("")

    result.output shouldNotContain "effective"
    result.output shouldNotContain "override"
  }
}
