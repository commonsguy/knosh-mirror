package com.commonsware.knosh.agents

import de.infix.testBalloon.framework.core.testSuite
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.types.instanceOf
import okio.Path.Companion.toPath
import okio.fakefilesystem.FakeFileSystem

val AgentListerTest by testSuite {
  val agentsDir = "/test/agents".toPath()

  fun FakeFileSystem.writeAgent(id: String, content: String, dir: okio.Path = agentsDir) {
    createDirectories(dir)
    write(dir / "$id.md") { writeUtf8(content) }
  }

  test("returns empty list when agents dir does not exist") {
    val fs = FakeFileSystem()
    val entries = listAgentEntries("/missing/agents".toPath(), fs)

    entries.shouldBeEmpty()
  }

  test("returns empty list when agents dir has no .md files") {
    val fs = FakeFileSystem()

    fs.createDirectories(agentsDir)
    fs.write(agentsDir / "readme.txt") { writeUtf8("not an agent") }

    val entries = listAgentEntries(agentsDir, fs)

    entries.shouldBeEmpty()
  }

  test("returns entry for valid agent with model and description") {
    val fs = FakeFileSystem()

    fs.writeAgent(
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

    val entries = listAgentEntries(agentsDir, fs)
    val result = entries.first { it is AgentEntryResult.Valid && it.entry.name == "my-agent" }
    val entry = (result as AgentEntryResult.Valid).entry

    entry.model shouldBe "anthropic/claude-sonnet-4-5"
    entry.description shouldBe "Does something useful"
  }

  test("description is null when not present in frontmatter") {
    val fs = FakeFileSystem()

    fs.writeAgent(
      "no-desc-agent",
      """
      ---
      model: ollama/llama3.2
      ---
      System prompt.
      """
        .trimIndent(),
    )

    val result =
      listAgentEntries(agentsDir, fs).first { it is AgentEntryResult.Valid && it.entry.name == "no-desc-agent" }
    val entry = (result as AgentEntryResult.Valid).entry

    entry.description.shouldBeNull()
  }

  test("skips file with no frontmatter") {
    val fs = FakeFileSystem()

    fs.writeAgent("no-frontmatter", "Just prose, no YAML.")

    val names = listAgentEntries(agentsDir, fs).filterIsInstance<AgentEntryResult.Valid>().map { it.entry.name }

    names.none { it == "no-frontmatter" } shouldBe true
  }

  test("skips file with missing model") {
    val fs = FakeFileSystem()

    fs.writeAgent(
      "no-model",
      """
      ---
      description: Has no model
      ---
      System prompt.
      """
        .trimIndent(),
    )

    val names = listAgentEntries(agentsDir, fs).filterIsInstance<AgentEntryResult.Valid>().map { it.entry.name }

    names.none { it == "no-model" } shouldBe true
  }

  test("skips disabled agent") {
    val fs = FakeFileSystem()

    fs.writeAgent(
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

    val names = listAgentEntries(agentsDir, fs).filterIsInstance<AgentEntryResult.Valid>().map { it.entry.name }

    names.none { it == "disabled-agent" } shouldBe true
  }

  test("returns ParseError for file with malformed frontmatter YAML") {
    val fs = FakeFileSystem()
    val dir = "/test/bad-yaml".toPath()

    fs.writeAgent("bad-yaml", "---\nmodel: ollama/name:tag\n---\n", dir)

    val results = listAgentEntries(dir, fs)
    val errors = results.filterIsInstance<AgentEntryResult.ParseError>()

    errors shouldHaveSize 1
    errors[0].name shouldBe "bad-yaml"
  }

  test("entries are sorted by name") {
    val fs = FakeFileSystem()

    fs.writeAgent("zebra", "---\nmodel: ollama/llama3.2\n---\n")
    fs.writeAgent("alpha", "---\nmodel: ollama/llama3.2\n---\n")

    val names = listAgentEntries(agentsDir, fs).filterIsInstance<AgentEntryResult.Valid>().map { it.entry.name }
    val alphaIndex = names.indexOf("alpha")
    val zebraIndex = names.indexOf("zebra")

    (alphaIndex < zebraIndex) shouldBe true
  }

  test("name is derived from filename without .md extension") {
    val fs = FakeFileSystem()

    fs.writeAgent("my-cool-agent", "---\nmodel: ollama/llama3.2\n---\n")

    val names = listAgentEntries(agentsDir, fs).filterIsInstance<AgentEntryResult.Valid>().map { it.entry.name }

    names.any { it == "my-cool-agent" } shouldBe true
  }

  test("agent with unquoted colon in model value returns ParseError result") {
    val fs = FakeFileSystem()
    val dir = "/test/colon-error".toPath()

    fs.writeAgent(
      "general",
      """
      ---
      model: ollama/qwen3.6:35b-a3b-nvfp4
      description: a general-purpose agent
      ---
      You are a helpful assistant.
      """
        .trimIndent(),
      dir,
    )

    val results = listAgentEntries(dir, fs)

    results shouldHaveSize 1
    val result = results[0]
    result shouldBe instanceOf<AgentEntryResult.ParseError>()
    (result as AgentEntryResult.ParseError).name shouldBe "general"
    result.message shouldContain "YAML"
    result.message shouldContain "quoted"
  }

  test("valid agents and parse errors are both returned from the same directory") {
    val fs = FakeFileSystem()
    val dir = "/test/mixed".toPath()

    fs.writeAgent("good", "---\nmodel: ollama/llama3.2\n---\nGood agent.", dir)
    fs.writeAgent("bad", "---\nmodel: ollama/name:tag\n---\nBad agent.", dir)

    val results = listAgentEntries(dir, fs)

    results shouldHaveSize 2
    results.filterIsInstance<AgentEntryResult.Valid>() shouldHaveSize 1
    results.filterIsInstance<AgentEntryResult.ParseError>() shouldHaveSize 1
  }

  test("listAgentEntries includes agent with non-literal disable field") {
    val fs = FakeFileSystem()
    val dir = "/test/nondisable".toPath()

    fs.writeAgent("agent", "---\nmodel: ollama/test-model\ndisable:\n  key: value\n---\n", dir)

    val results = listAgentEntries(dir, fs)

    results shouldHaveSize 1
    (results[0] as AgentEntryResult.Valid).entry.name shouldBe "agent"
  }

  // ── listAgentPermissionsEntries ──────────────────────────────────────────

  test("listAgentPermissionsEntries returns empty list when agents dir is empty") {
    val fs = FakeFileSystem()
    val dir = "/test/perms-empty".toPath()

    fs.createDirectories(dir)

    val entries = listAgentPermissionsEntries(dir, setOf("text-read", "text-write"), fs)

    entries.shouldBeEmpty()
  }

  test("listAgentPermissionsEntries returns empty permissions for agent without permission block") {
    val fs = FakeFileSystem()
    val dir = "/test/perms-no-perms".toPath()

    fs.writeAgent("simple", "---\nmodel: ollama/llama3.2\n---\nSystem prompt.", dir)

    val entries = listAgentPermissionsEntries(dir, setOf("text-read", "text-write"), fs)

    entries shouldHaveSize 1
    entries[0].agentName shouldBe "simple"
    entries[0].toolPermissions shouldBe emptyMap()
  }

  test("listAgentPermissionsEntries captures allow:* rule") {
    val fs = FakeFileSystem()
    val dir = "/test/perms-allow".toPath()

    fs.writeAgent(
      "permissioned",
      """
      ---
      model: ollama/llama3.2
      permission:
        text-write: allow
      ---
      """
        .trimIndent(),
      dir,
    )

    val entries = listAgentPermissionsEntries(dir, setOf("text-write"), fs)

    entries shouldHaveSize 1
    val rules = entries[0].toolPermissions.getValue("text-write")
    rules shouldHaveSize 1
    rules[0].pattern shouldBe "*"
    rules[0].isAllowed shouldBe true
  }

  test("listAgentPermissionsEntries captures deny:* rule") {
    val fs = FakeFileSystem()
    val dir = "/test/perms-deny".toPath()

    fs.writeAgent(
      "restricted",
      """
      ---
      model: ollama/llama3.2
      permission:
        text-write: deny
      ---
      """
        .trimIndent(),
      dir,
    )

    val entries = listAgentPermissionsEntries(dir, setOf("text-write"), fs)

    val rules = entries[0].toolPermissions.getValue("text-write")
    rules[0].pattern shouldBe "*"
    rules[0].isAllowed shouldBe false
  }

  test("listAgentPermissionsEntries captures pattern-based rules") {
    val fs = FakeFileSystem()
    val dir = "/test/perms-patterns".toPath()

    fs.writeAgent(
      "pattern-agent",
      """
      ---
      model: ollama/llama3.2
      permission:
        text-write:
          "/home/user/**": allow
          "*": deny
      ---
      """
        .trimIndent(),
      dir,
    )

    val entries = listAgentPermissionsEntries(dir, setOf("text-write"), fs)

    val rules = entries[0].toolPermissions.getValue("text-write")
    rules shouldHaveSize 2
    rules[0].pattern shouldBe "/home/user/**"
    rules[0].isAllowed shouldBe true
    rules[1].pattern shouldBe "*"
    rules[1].isAllowed shouldBe false
  }

  test("listAgentPermissionsEntries skips agents with YAML parse errors") {
    val fs = FakeFileSystem()
    val dir = "/test/perms-skip-error".toPath()

    fs.writeAgent("bad", "---\nmodel: ollama/bad:name\n---\n", dir)

    val entries = listAgentPermissionsEntries(dir, setOf("text-write"), fs)

    entries.shouldBeEmpty()
  }

  test("listAgentPermissionsEntries skips disabled agents") {
    val fs = FakeFileSystem()
    val dir = "/test/perms-disabled".toPath()

    fs.writeAgent("disabled", "---\nmodel: ollama/llama3.2\ndisable: true\n---\n", dir)

    val entries = listAgentPermissionsEntries(dir, setOf("text-write"), fs)

    entries.shouldBeEmpty()
  }

  test("listAgentEntries includes agent with non-boolean-string disable value") {
    val fs = FakeFileSystem()
    val dir = "/test/maybe-disable".toPath()

    fs.writeAgent("maybe-disabled", "---\nmodel: ollama/test-model\ndisable: maybe\n---\nSystem prompt.", dir)

    val results = listAgentEntries(dir, fs)

    results shouldHaveSize 1
    (results[0] as AgentEntryResult.Valid).entry.name shouldBe "maybe-disabled"
  }

  test("listAgentPermissionsEntries skips agent when loadAgentConfig throws due to invalid permission") {
    val fs = FakeFileSystem()
    val dir = "/test/perms-ask".toPath()

    fs.writeAgent(
      "agent-with-ask",
      """
      ---
      model: ollama/llama3.2
      permission:
        text-write: ask
      ---
      System prompt.
      """
        .trimIndent(),
      dir,
    )

    val entries = listAgentPermissionsEntries(dir, setOf("text-write"), fs)

    entries.shouldBeEmpty()
  }

  test("entry that throws while being read is silently skipped") {
    val fs = FakeFileSystem()
    val dir = "/test/unreadable".toPath()

    fs.writeAgent("good", "---\nmodel: ollama/llama3.2\n---\nGood agent.", dir)
    fs.createDirectories(dir / "not-a-file.md")

    val names = listAgentEntries(dir, fs).filterIsInstance<AgentEntryResult.Valid>().map { it.entry.name }

    names shouldBe listOf("good")
  }
}
