package com.commonsware.knosh.agents

import de.infix.testBalloon.framework.core.testSuite
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.types.instanceOf
import java.nio.file.Files
import kotlin.io.path.writeText

val AgentListerTest by testSuite {
  val agentsDir = Files.createTempDirectory("knosh-lister-test")

  fun writeAgent(id: String, content: String) {
    agentsDir.resolve("$id.md").writeText(content)
  }

  test("returns empty list when agents dir does not exist") {
    val missing = agentsDir.resolve("nonexistent-subdir")

    val entries = listAgentEntries(missing)

    entries.shouldBeEmpty()
  }

  test("returns empty list when agents dir has no .md files") {
    agentsDir.resolve("readme.txt").writeText("not an agent")

    val entries = listAgentEntries(agentsDir)

    entries.shouldBeEmpty()
  }

  test("returns entry for valid agent with model and description") {
    writeAgent(
      "my-agent",
      """
      ---
      model: anthropic/claude-sonnet-4-5
      description: Does something useful
      ---
      System prompt.
      """
        .trimIndent(),
    )

    val entries = listAgentEntries(agentsDir)
    val result = entries.first { it is AgentEntryResult.Valid && it.entry.name == "my-agent" }
    val entry = (result as AgentEntryResult.Valid).entry

    entry.model shouldBe "anthropic/claude-sonnet-4-5"
    entry.description shouldBe "Does something useful"
  }

  test("description is null when not present in frontmatter") {
    writeAgent(
      "no-desc-agent",
      """
      ---
      model: ollama/llama3.2
      ---
      System prompt.
      """
        .trimIndent(),
    )

    val result = listAgentEntries(agentsDir).first { it is AgentEntryResult.Valid && it.entry.name == "no-desc-agent" }
    val entry = (result as AgentEntryResult.Valid).entry

    entry.description.shouldBeNull()
  }

  test("skips file with no frontmatter") {
    writeAgent("no-frontmatter", "Just prose, no YAML.")

    val names = listAgentEntries(agentsDir).filterIsInstance<AgentEntryResult.Valid>().map { it.entry.name }

    names.none { it == "no-frontmatter" } shouldBe true
  }

  test("skips file with missing model") {
    writeAgent(
      "no-model",
      """
      ---
      description: Has no model
      ---
      System prompt.
      """
        .trimIndent(),
    )

    val names = listAgentEntries(agentsDir).filterIsInstance<AgentEntryResult.Valid>().map { it.entry.name }

    names.none { it == "no-model" } shouldBe true
  }

  test("skips disabled agent") {
    writeAgent(
      "disabled-agent",
      """
      ---
      model: ollama/llama3.2
      disable: true
      ---
      System prompt.
      """
        .trimIndent(),
    )

    val names = listAgentEntries(agentsDir).filterIsInstance<AgentEntryResult.Valid>().map { it.entry.name }

    names.none { it == "disabled-agent" } shouldBe true
  }

  test("returns ParseError for file with malformed frontmatter YAML") {
    val dir = Files.createTempDirectory("knosh-bad-yaml-test")
    dir
      .resolve("bad-yaml.md")
      .writeText(
        """
        ---
        model: ollama/name:tag
        ---
        """
          .trimIndent()
      )

    val results = listAgentEntries(dir)
    val errors = results.filterIsInstance<AgentEntryResult.ParseError>()

    errors shouldHaveSize 1
    errors[0].name shouldBe "bad-yaml"
  }

  test("entries are sorted by name") {
    writeAgent(
      "zebra",
      """
      ---
      model: ollama/llama3.2
      ---
      """
        .trimIndent(),
    )
    writeAgent(
      "alpha",
      """
      ---
      model: ollama/llama3.2
      ---
      """
        .trimIndent(),
    )

    val names = listAgentEntries(agentsDir).filterIsInstance<AgentEntryResult.Valid>().map { it.entry.name }
    val alphaIndex = names.indexOf("alpha")
    val zebraIndex = names.indexOf("zebra")

    (alphaIndex < zebraIndex) shouldBe true
  }

  test("name is derived from filename without .md extension") {
    writeAgent(
      "my-cool-agent",
      """
      ---
      model: ollama/llama3.2
      ---
      """
        .trimIndent(),
    )

    val names = listAgentEntries(agentsDir).filterIsInstance<AgentEntryResult.Valid>().map { it.entry.name }

    names.any { it == "my-cool-agent" } shouldBe true
  }

  test("agent with unquoted colon in model value returns ParseError result") {
    val dir = Files.createTempDirectory("knosh-colon-error")
    dir
      .resolve("general.md")
      .writeText(
        """
        ---
        model: ollama/qwen3.6:35b-a3b-nvfp4
        description: a general-purpose agent
        ---
        You are a helpful assistant.
        """
          .trimIndent()
      )

    val results = listAgentEntries(dir)

    results shouldHaveSize 1
    val result = results[0]
    result shouldBe instanceOf<AgentEntryResult.ParseError>()
    (result as AgentEntryResult.ParseError).name shouldBe "general"
    result.message shouldContain "YAML"
    result.message shouldContain "quoted"
  }

  test("valid agents and parse errors are both returned from the same directory") {
    val dir = Files.createTempDirectory("knosh-mixed-results")
    dir
      .resolve("good.md")
      .writeText(
        """
        ---
        model: ollama/llama3.2
        ---
        Good agent.
        """
          .trimIndent()
      )
    dir
      .resolve("bad.md")
      .writeText(
        """
        ---
        model: ollama/name:tag
        ---
        Bad agent.
        """
          .trimIndent()
      )

    val results = listAgentEntries(dir)

    results shouldHaveSize 2
    results.filterIsInstance<AgentEntryResult.Valid>() shouldHaveSize 1
    results.filterIsInstance<AgentEntryResult.ParseError>() shouldHaveSize 1
  }

  test("listAgentEntries silently skips files that throw IOException") {
    val dir = Files.createTempDirectory("knosh-list-ioerror")
    val unreadable = dir.resolve("bad.md")
    unreadable.writeText("---\nmodel: ollama/test\n---\n")
    unreadable.toFile().setReadable(false)

    try {
      if (!unreadable.toFile().canRead()) {
        val results = listAgentEntries(dir)
        results.shouldBeEmpty()
      }
    } finally {
      unreadable.toFile().setReadable(true)
    }
  }

  test("listAgentEntries includes agent with non-literal disable field") {
    val dir = Files.createTempDirectory("knosh-lister-nondisable")
    dir.resolve("agent.md").writeText("---\nmodel: ollama/test-model\ndisable:\n  key: value\n---\n")

    val results = listAgentEntries(dir)

    results shouldHaveSize 1
    (results[0] as AgentEntryResult.Valid).entry.name shouldBe "agent"
  }

  // ── listAgentPermissionsEntries ──────────────────────────────────────────

  test("listAgentPermissionsEntries returns empty list when agents dir is empty") {
    val dir = Files.createTempDirectory("knosh-perms-empty")

    val entries = listAgentPermissionsEntries(dir, setOf("text-read", "text-write"))

    entries.shouldBeEmpty()
  }

  test("listAgentPermissionsEntries returns empty permissions for agent without permission block") {
    val dir = Files.createTempDirectory("knosh-perms-no-perms")
    dir.resolve("simple.md").writeText("---\nmodel: ollama/llama3.2\n---\nSystem prompt.")

    val entries = listAgentPermissionsEntries(dir, setOf("text-read", "text-write"))

    entries shouldHaveSize 1
    entries[0].agentName shouldBe "simple"
    entries[0].toolPermissions shouldBe emptyMap()
  }

  test("listAgentPermissionsEntries captures allow:* rule") {
    val dir = Files.createTempDirectory("knosh-perms-allow")
    dir
      .resolve("permissioned.md")
      .writeText(
        """
        ---
        model: ollama/llama3.2
        permission:
          text-write: allow
        ---
        """
          .trimIndent()
      )

    val entries = listAgentPermissionsEntries(dir, setOf("text-write"))

    entries shouldHaveSize 1
    val rules = entries[0].toolPermissions.getValue("text-write")
    rules shouldHaveSize 1
    rules[0].pattern shouldBe "*"
    rules[0].isAllowed shouldBe true
  }

  test("listAgentPermissionsEntries captures deny:* rule") {
    val dir = Files.createTempDirectory("knosh-perms-deny")
    dir
      .resolve("restricted.md")
      .writeText(
        """
        ---
        model: ollama/llama3.2
        permission:
          text-write: deny
        ---
        """
          .trimIndent()
      )

    val entries = listAgentPermissionsEntries(dir, setOf("text-write"))

    val rules = entries[0].toolPermissions.getValue("text-write")
    rules[0].pattern shouldBe "*"
    rules[0].isAllowed shouldBe false
  }

  test("listAgentPermissionsEntries captures pattern-based rules") {
    val dir = Files.createTempDirectory("knosh-perms-patterns")
    dir
      .resolve("pattern-agent.md")
      .writeText(
        """
        ---
        model: ollama/llama3.2
        permission:
          text-write:
            "/home/user/**": allow
            "*": deny
        ---
        """
          .trimIndent()
      )

    val entries = listAgentPermissionsEntries(dir, setOf("text-write"))

    val rules = entries[0].toolPermissions.getValue("text-write")
    rules shouldHaveSize 2
    rules[0].pattern shouldBe "/home/user/**"
    rules[0].isAllowed shouldBe true
    rules[1].pattern shouldBe "*"
    rules[1].isAllowed shouldBe false
  }

  test("listAgentPermissionsEntries skips agents with YAML parse errors") {
    val dir = Files.createTempDirectory("knosh-perms-skip-error")
    dir.resolve("bad.md").writeText("---\nmodel: ollama/bad:name\n---\n")

    val entries = listAgentPermissionsEntries(dir, setOf("text-write"))

    entries.shouldBeEmpty()
  }

  test("listAgentPermissionsEntries skips disabled agents") {
    val dir = Files.createTempDirectory("knosh-perms-disabled")
    dir.resolve("disabled.md").writeText("---\nmodel: ollama/llama3.2\ndisable: true\n---\n")

    val entries = listAgentPermissionsEntries(dir, setOf("text-write"))

    entries.shouldBeEmpty()
  }

  test("listAgentEntries includes agent with non-boolean-string disable value") {
    val dir = Files.createTempDirectory("knosh-lister-maybe-disable")
    dir.resolve("maybe-disabled.md").writeText("---\nmodel: ollama/test-model\ndisable: maybe\n---\nSystem prompt.")

    val results = listAgentEntries(dir)

    results shouldHaveSize 1
    (results[0] as AgentEntryResult.Valid).entry.name shouldBe "maybe-disabled"
  }
}
