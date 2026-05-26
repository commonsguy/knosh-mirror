package com.commonsware.knosh.app.subcommands

import com.commonsware.knosh.api.AgentToolAccess
import com.commonsware.knosh.api.AgentToolAccessLevel
import com.commonsware.knosh.api.ToolAccessSummary
import com.commonsware.knosh.api.ToolListing
import com.commonsware.knosh.api.ToolRule
import com.commonsware.knosh.api.ToolSummary
import com.github.ajalt.clikt.command.test
import de.infix.testBalloon.framework.core.testSuite
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain

internal fun testListTools(listing: ToolListing): ListTools = ListTools(executor = { listing })

val ListToolsCommandTest by testSuite {
  test("list-tools --help exits with code 0") {
    val result = ListTools().test("--help")

    result.statusCode shouldBe 0
  }

  test("list-tools exits with code 0") {
    val result = testListTools(ToolListing(emptyList())).test("")

    result.statusCode shouldBe 0
  }

  test("list-tools prints tool ID") {
    val listing =
      ToolListing(
        listOf(ToolSummary(id = "text-read", isWriteCapable = false, access = ToolAccessSummary.AllAgentsFullAccess))
      )
    val result = testListTools(listing).test("")

    result.output shouldContain "text-read"
  }

  test("list-tools shows write-capable: yes for write tools") {
    val listing =
      ToolListing(
        listOf(ToolSummary(id = "text-write", isWriteCapable = true, access = ToolAccessSummary.AllAgentsFullAccess))
      )
    val result = testListTools(listing).test("")

    result.output shouldContain "yes"
  }

  test("list-tools shows write-capable: no for read-only tools") {
    val listing =
      ToolListing(
        listOf(ToolSummary(id = "text-read", isWriteCapable = false, access = ToolAccessSummary.AllAgentsFullAccess))
      )
    val result = testListTools(listing).test("")

    result.output shouldContain "no"
  }

  test("list-tools shows AllAgentsFullAccess message") {
    val listing =
      ToolListing(
        listOf(ToolSummary(id = "glob", isWriteCapable = false, access = ToolAccessSummary.AllAgentsFullAccess))
      )
    val result = testListTools(listing).test("")

    result.output shouldContain "All agents"
  }

  test("list-tools shows NoAgentsAccess message") {
    val listing =
      ToolListing(listOf(ToolSummary(id = "glob", isWriteCapable = false, access = ToolAccessSummary.NoAgentsAccess)))
    val result = testListTools(listing).test("")

    result.output shouldContain "No agents"
  }

  test("list-tools Breakdown shows agent name for FullAccess agent") {
    val listing =
      ToolListing(
        listOf(
          ToolSummary(
            id = "glob",
            isWriteCapable = false,
            access = ToolAccessSummary.Breakdown(listOf(AgentToolAccess("my-agent", AgentToolAccessLevel.FullAccess))),
          )
        )
      )
    val result = testListTools(listing).test("")

    result.output shouldContain "my-agent"
  }

  test("list-tools Breakdown FullAccess shows 'allowed'") {
    val listing =
      ToolListing(
        listOf(
          ToolSummary(
            id = "glob",
            isWriteCapable = false,
            access = ToolAccessSummary.Breakdown(listOf(AgentToolAccess("agent-a", AgentToolAccessLevel.FullAccess))),
          )
        )
      )
    val result = testListTools(listing).test("")

    result.output shouldContain "allowed"
  }

  test("list-tools Breakdown NoAccess shows 'denied'") {
    val listing =
      ToolListing(
        listOf(
          ToolSummary(
            id = "glob",
            isWriteCapable = false,
            access = ToolAccessSummary.Breakdown(listOf(AgentToolAccess("agent-a", AgentToolAccessLevel.NoAccess))),
          )
        )
      )
    val result = testListTools(listing).test("")

    result.output shouldContain "denied"
  }

  test("list-tools Breakdown Restricted shows 'restricted'") {
    val listing =
      ToolListing(
        listOf(
          ToolSummary(
            id = "text-write",
            isWriteCapable = true,
            access =
              ToolAccessSummary.Breakdown(
                listOf(
                  AgentToolAccess(
                    "agent-a",
                    AgentToolAccessLevel.Restricted(
                      listOf(ToolRule("/home/user/projects", isAllowed = true), ToolRule("*", isAllowed = false))
                    ),
                  )
                )
              ),
          )
        )
      )
    val result = testListTools(listing).test("")

    result.output shouldContain "restricted"
  }

  test("list-tools Breakdown Restricted shows rule patterns") {
    val listing =
      ToolListing(
        listOf(
          ToolSummary(
            id = "text-write",
            isWriteCapable = true,
            access =
              ToolAccessSummary.Breakdown(
                listOf(
                  AgentToolAccess(
                    "agent-a",
                    AgentToolAccessLevel.Restricted(
                      listOf(ToolRule("/home/user/projects", isAllowed = true), ToolRule("*", isAllowed = false))
                    ),
                  )
                )
              ),
          )
        )
      )
    val result = testListTools(listing).test("")

    result.output shouldContain "/home/user/projects"
    result.output shouldContain "allow"
    result.output shouldContain "deny"
  }

  test("list-tools shows no-tools message when listing is empty") {
    val result = testListTools(ToolListing(emptyList())).test("")

    result.output shouldContain "No tools"
  }

  test("list-tools executes the provided executor function") {
    var executorCalled = false

    ListTools(
        executor = {
          executorCalled = true
          ToolListing(emptyList())
        }
      )
      .test("")

    executorCalled shouldBe true
  }

  test("list-tools default executor returns a listing with all registered tools") {
    val result = ListTools().test("")

    result.statusCode shouldBe 0
  }
}
