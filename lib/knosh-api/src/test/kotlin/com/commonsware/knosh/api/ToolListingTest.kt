package com.commonsware.knosh.api

import com.commonsware.knosh.agents.AgentPermissionsEntry
import com.commonsware.knosh.agents.ToolPermission
import de.infix.testBalloon.framework.core.testSuite
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.instanceOf

val ToolListingTest by testSuite {

  // ── no agents ─────────────────────────────────────────────────────────────

  test("buildToolListing with no agents: all tools have AllAgentsFullAccess") {
    val listing = buildToolListing(emptyList())

    listing.tools.forEach { tool -> tool.access shouldBe ToolAccessSummary.AllAgentsFullAccess }
  }

  test("buildToolListing with no agents: produces one entry per registered tool") {
    val listing = buildToolListing(emptyList())

    listing.tools shouldHaveSize allToolIds.size
  }

  test("buildToolListing with no agents: tool IDs match allToolIds in order") {
    val listing = buildToolListing(emptyList())

    listing.tools.map { it.id } shouldBe allToolIds
  }

  test("buildToolListing marks write-capable tools correctly") {
    val listing = buildToolListing(emptyList())

    val writeTool = listing.tools.first { it.id == "text-write" }
    writeTool.isWriteCapable shouldBe true
  }

  test("buildToolListing marks read-only tools correctly") {
    val listing = buildToolListing(emptyList())

    val readTool = listing.tools.first { it.id == "text-read" }
    readTool.isWriteCapable shouldBe false
  }

  // ── single agent, no restrictions ────────────────────────────────────────

  test("buildToolListing: agent with no permissions gives AllAgentsFullAccess for every tool") {
    val agents = listOf(AgentPermissionsEntry("agent-a", emptyMap()))
    val listing = buildToolListing(agents)

    listing.tools.forEach { tool -> tool.access shouldBe ToolAccessSummary.AllAgentsFullAccess }
  }

  test("buildToolListing: agent with allow:* gives AllAgentsFullAccess") {
    val agents =
      listOf(AgentPermissionsEntry("agent-a", mapOf("text-write" to listOf(ToolPermission("*", isAllowed = true)))))
    val listing = buildToolListing(agents)

    val textWrite = listing.tools.first { it.id == "text-write" }
    textWrite.access shouldBe ToolAccessSummary.AllAgentsFullAccess
  }

  test("buildToolListing: agent with empty rules list gives AllAgentsFullAccess") {
    val agents = listOf(AgentPermissionsEntry("agent-a", mapOf("text-write" to emptyList())))
    val listing = buildToolListing(agents)

    val textWrite = listing.tools.first { it.id == "text-write" }
    textWrite.access shouldBe ToolAccessSummary.AllAgentsFullAccess
  }

  // ── single agent, deny all ───────────────────────────────────────────────

  test("buildToolListing: agent with deny:* gives NoAgentsAccess") {
    val agents =
      listOf(AgentPermissionsEntry("agent-a", mapOf("text-write" to listOf(ToolPermission("*", isAllowed = false)))))
    val listing = buildToolListing(agents)

    val textWrite = listing.tools.first { it.id == "text-write" }
    textWrite.access shouldBe ToolAccessSummary.NoAgentsAccess
  }

  // ── single agent, pattern-based restrictions ──────────────────────────────

  test("buildToolListing: agent with pattern rules gives Breakdown with Restricted") {
    val agents =
      listOf(
        AgentPermissionsEntry(
          "agent-a",
          mapOf(
            "text-write" to
              listOf(ToolPermission("/home/user/projects", isAllowed = true), ToolPermission("*", isAllowed = false))
          ),
        )
      )
    val listing = buildToolListing(agents)

    val textWrite = listing.tools.first { it.id == "text-write" }
    val breakdown = textWrite.access as ToolAccessSummary.Breakdown
    breakdown.perAgent shouldHaveSize 1
    val agentAccess = breakdown.perAgent[0]
    agentAccess.agentName shouldBe "agent-a"
    agentAccess.access shouldBe instanceOf<AgentToolAccessLevel.Restricted>()
  }

  test("buildToolListing: Restricted access includes converted ToolRules") {
    val agents =
      listOf(
        AgentPermissionsEntry(
          "agent-a",
          mapOf(
            "text-write" to
              listOf(ToolPermission("/home/user/projects", isAllowed = true), ToolPermission("*", isAllowed = false))
          ),
        )
      )
    val listing = buildToolListing(agents)

    val textWrite = listing.tools.first { it.id == "text-write" }
    val restricted =
      (textWrite.access as ToolAccessSummary.Breakdown).perAgent[0].access as AgentToolAccessLevel.Restricted
    restricted.rules shouldHaveSize 2
    restricted.rules[0].pattern shouldBe "/home/user/projects"
    restricted.rules[0].isAllowed shouldBe true
    restricted.rules[1].pattern shouldBe "*"
    restricted.rules[1].isAllowed shouldBe false
  }

  // ── multiple agents ───────────────────────────────────────────────────────

  test("buildToolListing: two agents both FullAccess gives AllAgentsFullAccess") {
    val agents = listOf(AgentPermissionsEntry("agent-a", emptyMap()), AgentPermissionsEntry("agent-b", emptyMap()))
    val listing = buildToolListing(agents)

    val textWrite = listing.tools.first { it.id == "text-write" }
    textWrite.access shouldBe ToolAccessSummary.AllAgentsFullAccess
  }

  test("buildToolListing: two agents both NoAccess gives NoAgentsAccess") {
    val deny = listOf(ToolPermission("*", isAllowed = false))
    val agents =
      listOf(
        AgentPermissionsEntry("agent-a", mapOf("text-write" to deny)),
        AgentPermissionsEntry("agent-b", mapOf("text-write" to deny)),
      )
    val listing = buildToolListing(agents)

    val textWrite = listing.tools.first { it.id == "text-write" }
    textWrite.access shouldBe ToolAccessSummary.NoAgentsAccess
  }

  test("buildToolListing: one FullAccess and one NoAccess gives Breakdown") {
    val agents =
      listOf(
        AgentPermissionsEntry("agent-a", emptyMap()),
        AgentPermissionsEntry("agent-b", mapOf("text-write" to listOf(ToolPermission("*", isAllowed = false)))),
      )
    val listing = buildToolListing(agents)

    val textWrite = listing.tools.first { it.id == "text-write" }
    val breakdown = textWrite.access as ToolAccessSummary.Breakdown
    breakdown.perAgent shouldHaveSize 2
  }

  test("buildToolListing Breakdown: FullAccess agent shows FullAccess") {
    val agents =
      listOf(
        AgentPermissionsEntry("agent-a", emptyMap()),
        AgentPermissionsEntry("agent-b", mapOf("text-write" to listOf(ToolPermission("*", isAllowed = false)))),
      )
    val listing = buildToolListing(agents)

    val textWrite = listing.tools.first { it.id == "text-write" }
    val breakdown = textWrite.access as ToolAccessSummary.Breakdown
    val agentA = breakdown.perAgent.first { it.agentName == "agent-a" }
    agentA.access shouldBe AgentToolAccessLevel.FullAccess
  }

  test("buildToolListing Breakdown: denied agent shows NoAccess") {
    val agents =
      listOf(
        AgentPermissionsEntry("agent-a", emptyMap()),
        AgentPermissionsEntry("agent-b", mapOf("text-write" to listOf(ToolPermission("*", isAllowed = false)))),
      )
    val listing = buildToolListing(agents)

    val textWrite = listing.tools.first { it.id == "text-write" }
    val breakdown = textWrite.access as ToolAccessSummary.Breakdown
    val agentB = breakdown.perAgent.first { it.agentName == "agent-b" }
    agentB.access shouldBe AgentToolAccessLevel.NoAccess
  }

  // ── edge case: ensure both single-rule branches are fully covered ─────────────────────────

  test("buildToolListing: single allow:* rule gives FullAccess") {
    val agents =
      listOf(AgentPermissionsEntry("agent-a", mapOf("glob" to listOf(ToolPermission("*", isAllowed = true)))))
    val listing = buildToolListing(agents)

    val glob = listing.tools.first { it.id == "glob" }
    glob.access shouldBe ToolAccessSummary.AllAgentsFullAccess
  }

  test("buildToolListing: single deny:* rule gives NoAccess") {
    val agents =
      listOf(AgentPermissionsEntry("agent-a", mapOf("glob" to listOf(ToolPermission("*", isAllowed = false)))))
    val listing = buildToolListing(agents)

    val glob = listing.tools.first { it.id == "glob" }
    glob.access shouldBe ToolAccessSummary.NoAgentsAccess
  }

  test("buildToolListing: single rule with non-wildcard pattern gives Restricted") {
    val agents =
      listOf(
        AgentPermissionsEntry("agent-a", mapOf("text-write" to listOf(ToolPermission("/home/**", isAllowed = true))))
      )
    val listing = buildToolListing(agents)

    val textWrite = listing.tools.first { it.id == "text-write" }
    textWrite.access as ToolAccessSummary.Breakdown
  }

  test("buildToolListing: single * deny rule returns NoAccess for all agents") {
    val agents =
      listOf(AgentPermissionsEntry("test-agent", mapOf("create-directory" to listOf(ToolPermission("*", false)))))
    val listing = buildToolListing(agents)

    val tool = listing.tools.first { it.id == "create-directory" }
    tool.access shouldBe ToolAccessSummary.NoAgentsAccess
  }

  test("buildToolListing: two-rule agent with * deny as last rule gives Breakdown with Restricted") {
    val agents =
      listOf(
        AgentPermissionsEntry(
          "test-agent",
          mapOf("text-write" to listOf(ToolPermission("/tmp/**", true), ToolPermission("*", false))),
        )
      )
    val listing = buildToolListing(agents)

    val tool = listing.tools.first { it.id == "text-write" }
    val breakdown = tool.access as ToolAccessSummary.Breakdown
    val restricted = breakdown.perAgent[0].access as AgentToolAccessLevel.Restricted
    restricted.rules shouldHaveSize 2
    restricted.rules[1].isAllowed shouldBe false
  }
}
