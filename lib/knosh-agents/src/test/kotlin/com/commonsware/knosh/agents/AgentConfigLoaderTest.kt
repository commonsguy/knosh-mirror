package com.commonsware.knosh.agents

import com.commonsware.knosh.common.ToolPermission
import de.infix.testBalloon.framework.core.testSuite
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.maps.shouldContainKey
import io.kotest.matchers.maps.shouldNotContainKey
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import okio.Path.Companion.toPath
import okio.fakefilesystem.FakeFileSystem

val AgentConfigLoaderTest by testSuite {
  val agentsDir = "/test/agents".toPath()

  fun FakeFileSystem.writeAgent(id: String, content: String) {
    createDirectories(agentsDir)
    write(agentsDir / "$id.md") { writeUtf8(content) }
  }

  // Tool names used in permission tests — passed explicitly to loadAgentConfig so the
  // ToolRegistry remains the runtime source of truth while tests stay self-contained.
  val allToolNames =
    setOf(
      "create-directory",
      "delete-file",
      "file-info",
      "get-working-directory",
      "glob",
      "grep",
      "list-directory-tree",
      "move-content",
      "text-edit",
      "text-read",
      "text-write",
      "web-fetch",
    )

  test("file not found throws AgentConfigException with path in message") {
    val fs = FakeFileSystem()
    val ex = shouldThrow<AgentConfigException> { loadAgentConfig("missing", allToolNames, agentsDir, fs) }

    ex.message shouldContain "missing"
    ex.message shouldContain "not found"
  }

  test("malformed frontmatter YAML throws AgentConfigException mentioning malformed frontmatter") {
    val fs = FakeFileSystem()

    fs.writeAgent(
      "bad-yaml",
      """
      ---
      model: ollama/nemotron-3-nano:latest
      ---
      """
        .trimIndent(),
    )

    val ex = shouldThrow<AgentConfigException> { loadAgentConfig("bad-yaml", allToolNames, agentsDir, fs) }

    ex.message shouldContain "malformed frontmatter"
    ex.message shouldNotContain "LinkedHashMap"
  }

  test("file with no frontmatter throws AgentConfigException mentioning frontmatter") {
    val fs = FakeFileSystem()

    fs.writeAgent("no-frontmatter", "Just a plain Markdown file with no YAML.")

    val ex = shouldThrow<AgentConfigException> { loadAgentConfig("no-frontmatter", allToolNames, agentsDir, fs) }

    ex.message shouldContain "frontmatter"
  }

  test("missing model property throws AgentConfigException mentioning model") {
    val fs = FakeFileSystem()

    fs.writeAgent(
      "no-model",
      """
      ---
      temperature: 0.5
      ---
      """
        .trimIndent(),
    )

    val ex = shouldThrow<AgentConfigException> { loadAgentConfig("no-model", allToolNames, agentsDir, fs) }

    ex.message shouldContain "model"
  }

  test("model without slash throws AgentConfigException mentioning model") {
    val fs = FakeFileSystem()

    fs.writeAgent(
      "no-slash",
      """
      ---
      model: nemotron-3-nano
      ---
      """
        .trimIndent(),
    )

    val ex = shouldThrow<AgentConfigException> { loadAgentConfig("no-slash", allToolNames, agentsDir, fs) }

    ex.message shouldContain "model"
  }

  test("disable true throws AgentConfigException mentioning disabled") {
    val fs = FakeFileSystem()

    fs.writeAgent(
      "disabled",
      """
      ---
      model: ollama/test
      disable: true
      ---
      """
        .trimIndent(),
    )

    val ex = shouldThrow<AgentConfigException> { loadAgentConfig("disabled", allToolNames, agentsDir, fs) }

    ex.message shouldContain "disabled"
  }

  test("minimal config with only model loads successfully") {
    val fs = FakeFileSystem()

    fs.writeAgent(
      "minimal",
      """
      ---
      model: ollama/nemotron-3-nano
      ---
      """
        .trimIndent(),
    )

    val config = loadAgentConfig("minimal", allToolNames, agentsDir, fs)

    config.modelProvider shouldBe "ollama"
    config.modelName shouldBe "nemotron-3-nano"
    config.temperature.shouldBeNull()
    config.disable shouldBe false
    config.permissions shouldBe emptyMap()
    config.systemPrompt shouldBe ""
  }

  test("all scalar properties are parsed correctly") {
    val fs = FakeFileSystem()

    fs.writeAgent(
      "full",
      """
      ---
      model: ollama/nemotron-3-nano
      temperature: 0.7
      disable: false
      ---
      """
        .trimIndent(),
    )

    val config = loadAgentConfig("full", allToolNames, agentsDir, fs)

    config.modelProvider shouldBe "ollama"
    config.modelName shouldBe "nemotron-3-nano"
    config.temperature shouldBe 0.7
    config.disable shouldBe false
  }

  test("contextLength is parsed from YAML when present") {
    val fs = FakeFileSystem()

    fs.writeAgent(
      "with-context-length",
      """
      ---
      model: ollama/test
      contextLength: 65536
      ---
      """
        .trimIndent(),
    )

    val config = loadAgentConfig("with-context-length", allToolNames, agentsDir, fs)

    config.contextLength shouldBe 65536L
  }

  test("contextLength defaults to 131072 when absent") {
    val fs = FakeFileSystem()

    fs.writeAgent(
      "no-context-length",
      """
      ---
      model: ollama/test
      ---
      """
        .trimIndent(),
    )

    val config = loadAgentConfig("no-context-length", allToolNames, agentsDir, fs)

    config.contextLength shouldBe 131_072L
  }

  test("non-integer contextLength throws AgentConfigException mentioning contextLength") {
    val fs = FakeFileSystem()

    fs.writeAgent(
      "bad-context-length",
      """
      ---
      model: ollama/test
      contextLength: not-a-number
      ---
      """
        .trimIndent(),
    )

    val ex = shouldThrow<AgentConfigException> { loadAgentConfig("bad-context-length", allToolNames, agentsDir, fs) }

    ex.message shouldContain "contextLength"
  }

  test("system prompt is extracted from Markdown body") {
    val fs = FakeFileSystem()

    fs.writeAgent(
      "with-prompt",
      """
      ---
      model: ollama/test
      ---
      You are a helpful assistant.
      """
        .trimIndent(),
    )

    val config = loadAgentConfig("with-prompt", allToolNames, agentsDir, fs)

    config.systemPrompt shouldBe "You are a helpful assistant."
  }

  test("simple permissions become single-entry lists with wildcard pattern") {
    val fs = FakeFileSystem()

    fs.writeAgent(
      "simple-perms",
      """
      ---
      model: ollama/test
      permission:
        text-edit: deny
        web-fetch: allow
      ---
      """
        .trimIndent(),
    )

    val config = loadAgentConfig("simple-perms", allToolNames, agentsDir, fs)

    config.permissions shouldContainKey "text-edit"
    config.permissions["text-edit"] shouldBe listOf(ToolPermission("*", isAllowed = false))
    config.permissions["web-fetch"] shouldBe listOf(ToolPermission("*", isAllowed = true))
  }

  test("complex permissions preserve pattern order") {
    val fs = FakeFileSystem()

    fs.writeAgent(
      "complex-perms",
      """
      ---
      model: ollama/test
      permission:
        glob:
          "src/**": allow
          "build/**": deny
          "*": deny
      ---
      """
        .trimIndent(),
    )

    val config = loadAgentConfig("complex-perms", allToolNames, agentsDir, fs)

    config.permissions["glob"] shouldBe
      listOf(
        ToolPermission("src/**", isAllowed = true),
        ToolPermission("build/**", isAllowed = false),
        ToolPermission("*", isAllowed = false),
      )
  }

  test("mixed simple and complex permissions both parse") {
    val fs = FakeFileSystem()

    fs.writeAgent(
      "mixed-perms",
      """
      ---
      model: ollama/test
      permission:
        text-edit: deny
        glob:
          "src/**": allow
          "*": deny
        web-fetch: deny
      ---
      """
        .trimIndent(),
    )

    val config = loadAgentConfig("mixed-perms", allToolNames, agentsDir, fs)

    config.permissions["text-edit"] shouldBe listOf(ToolPermission("*", isAllowed = false))
    config.permissions["glob"] shouldBe
      listOf(ToolPermission("src/**", isAllowed = true), ToolPermission("*", isAllowed = false))
    config.permissions["web-fetch"] shouldBe listOf(ToolPermission("*", isAllowed = false))
  }

  test("unknown tool names are filtered out of permission map") {
    val fs = FakeFileSystem()

    fs.writeAgent(
      "unknown-tool",
      """
      ---
      model: ollama/test
      permission:
        bash: deny
        text-edit: deny
      ---
      """
        .trimIndent(),
    )

    val config = loadAgentConfig("unknown-tool", setOf("text-edit"), agentsDir, fs)

    config.permissions shouldNotContainKey "bash"
    config.permissions shouldContainKey "text-edit"
  }

  test("ask permission throws AgentConfigException mentioning ask and not supported") {
    val fs = FakeFileSystem()

    fs.writeAgent(
      "ask-perm",
      """
      ---
      model: ollama/test
      permission:
        text-edit: ask
      ---
      """
        .trimIndent(),
    )

    val ex = shouldThrow<AgentConfigException> { loadAgentConfig("ask-perm", allToolNames, agentsDir, fs) }

    ex.message shouldContain "ask"
    ex.message shouldContain "not supported"
  }

  test("invalid permission value throws AgentConfigException with value and tool name") {
    val fs = FakeFileSystem()

    fs.writeAgent(
      "bad-perm",
      """
      ---
      model: ollama/test
      permission:
        text-edit: foobar
      ---
      """
        .trimIndent(),
    )

    val ex = shouldThrow<AgentConfigException> { loadAgentConfig("bad-perm", allToolNames, agentsDir, fs) }

    ex.message shouldContain "foobar"
    ex.message shouldContain "text-edit"
  }

  test("invalid permission value in complex entry throws AgentConfigException") {
    val fs = FakeFileSystem()

    fs.writeAgent(
      "bad-perm-complex",
      """
      ---
      model: ollama/test
      permission:
        glob:
          "src/**": allow
          "*": foobar
      ---
      """
        .trimIndent(),
    )

    val ex = shouldThrow<AgentConfigException> { loadAgentConfig("bad-perm-complex", allToolNames, agentsDir, fs) }

    ex.message shouldContain "foobar"
    ex.message shouldContain "glob"
  }

  test("external_directory entries are collected into externalDirectories map") {
    val fs = FakeFileSystem()

    fs.writeAgent(
      "ext-dirs",
      """
      ---
      model: ollama/test
      permission:
        external_directory:
          "~/projects/personal/*": allow
          "~/tmp/*": deny
      ---
      """
        .trimIndent(),
    )

    val config = loadAgentConfig("ext-dirs", allToolNames, agentsDir, fs)
    val home = System.getProperty("user.home")

    config.externalDirectories["$home/projects/personal/*"] shouldBe true
    config.externalDirectories["$home/tmp/*"] shouldBe false
  }

  test("external_directory does not appear in tool permissions map") {
    val fs = FakeFileSystem()

    fs.writeAgent(
      "ext-dirs-not-in-perms",
      """
      ---
      model: ollama/test
      permission:
        external_directory:
          "~/projects/*": allow
        text-edit: deny
      ---
      """
        .trimIndent(),
    )

    val config = loadAgentConfig("ext-dirs-not-in-perms", allToolNames, agentsDir, fs)
    val home = System.getProperty("user.home")

    config.permissions shouldNotContainKey "external_directory"
    config.permissions shouldContainKey "text-edit"
    config.externalDirectories["$home/projects/*"] shouldBe true
  }

  test("scalar external_directory value throws AgentConfigException") {
    val fs = FakeFileSystem()

    fs.writeAgent(
      "ext-dir-scalar",
      """
      ---
      model: ollama/test
      permission:
        external_directory: allow
      ---
      """
        .trimIndent(),
    )

    val ex = shouldThrow<AgentConfigException> { loadAgentConfig("ext-dir-scalar", allToolNames, agentsDir, fs) }

    ex.message shouldContain "external_directory"
  }

  test("no external_directory in YAML results in empty externalDirectories map") {
    val fs = FakeFileSystem()

    fs.writeAgent(
      "no-ext-dirs",
      """
      ---
      model: ollama/test
      ---
      """
        .trimIndent(),
    )

    val config = loadAgentConfig("no-ext-dirs", allToolNames, agentsDir, fs)

    config.externalDirectories shouldBe emptyMap()
  }

  test("unknown frontmatter properties are ignored") {
    val fs = FakeFileSystem()

    fs.writeAgent(
      "extra-props",
      """
      ---
      model: ollama/test
      description: This agent does stuff
      someUnknownKey: 42
      ---
      """
        .trimIndent(),
    )

    val config = loadAgentConfig("extra-props", allToolNames, agentsDir, fs)

    config.modelProvider shouldBe "ollama"
    config.modelName shouldBe "test"
  }

  test("file with opening --- but no closing --- throws AgentConfigException mentioning frontmatter") {
    val fs = FakeFileSystem()

    fs.writeAgent(
      "unclosed-frontmatter",
      """
      ---
      model: ollama/test
      """
        .trimIndent(),
    )

    val ex = shouldThrow<AgentConfigException> { loadAgentConfig("unclosed-frontmatter", allToolNames, agentsDir, fs) }

    ex.message shouldContain "frontmatter"
  }

  test("external_directory entry with null value throws AgentConfigException mentioning external_directory") {
    val fs = FakeFileSystem()

    fs.writeAgent(
      "null-ext-dir-value",
      """
      ---
      model: ollama/test
      permission:
        external_directory:
          "~/projects/*": ~
      ---
      """
        .trimIndent(),
    )

    val ex = shouldThrow<AgentConfigException> { loadAgentConfig("null-ext-dir-value", allToolNames, agentsDir, fs) }

    ex.message shouldContain "external_directory"
  }

  test("complex tool permission with null value throws AgentConfigException mentioning tool name") {
    val fs = FakeFileSystem()

    fs.writeAgent(
      "null-complex-perm",
      """
      ---
      model: ollama/test
      permission:
        glob:
          "src/**": ~
      ---
      """
        .trimIndent(),
    )

    val ex = shouldThrow<AgentConfigException> { loadAgentConfig("null-complex-perm", allToolNames, agentsDir, fs) }

    ex.message shouldContain "glob"
  }

  test("description is null when not in frontmatter") {
    val fs = FakeFileSystem()

    fs.writeAgent(
      "no-desc",
      """
      ---
      model: ollama/nemotron-3-nano
      ---
      System prompt.
      """
        .trimIndent(),
    )

    val config = loadAgentConfig("no-desc", allToolNames, agentsDir, fs)

    config.description.shouldBeNull()
  }

  test("description is parsed from frontmatter") {
    val fs = FakeFileSystem()

    fs.writeAgent(
      "has-desc",
      """
      ---
      model: ollama/nemotron-3-nano
      description: Does something useful
      ---
      System prompt.
      """
        .trimIndent(),
    )

    val config = loadAgentConfig("has-desc", allToolNames, agentsDir, fs)

    config.description shouldBe "Does something useful"
  }

  test("agent with temperature in frontmatter parses temperature correctly") {
    val fs = FakeFileSystem()

    fs.writeAgent(
      "temp-agent",
      """
      ---
      model: ollama/test-model
      temperature: 0.7
      ---
      System prompt.
      """
        .trimIndent(),
    )

    val config = loadAgentConfig("temp-agent", allToolNames, agentsDir, fs)

    config.temperature shouldBe 0.7
  }

  test("agent with contextLength in frontmatter parses contextLength correctly") {
    val fs = FakeFileSystem()

    fs.writeAgent(
      "ctx-agent",
      """
      ---
      model: ollama/test-model
      contextLength: 65536
      ---
      System prompt.
      """
        .trimIndent(),
    )

    val config = loadAgentConfig("ctx-agent", allToolNames, agentsDir, fs)

    config.contextLength shouldBe 65536L
  }

  test("agent with non-literal disable field treats disable as false") {
    val fs = FakeFileSystem()

    fs.writeAgent(
      "nondisable-agent",
      """
      ---
      model: ollama/test-model
      disable:
        key: value
      ---
      System prompt.
      """
        .trimIndent(),
    )

    val config = loadAgentConfig("nondisable-agent", allToolNames, agentsDir, fs)

    config.disable shouldBe false
  }

  test("agent with model as YAML map throws AgentConfigException mentioning model") {
    val fs = FakeFileSystem()

    fs.writeAgent(
      "mapmodel-agent",
      """
      ---
      model:
        provider: ollama
        name: test
      ---
      System prompt.
      """
        .trimIndent(),
    )

    val ex = shouldThrow<AgentConfigException> { loadAgentConfig("mapmodel-agent", allToolNames, agentsDir, fs) }

    ex.message shouldContain "model"
  }

  test("agent with YAML list as tool permission value silently skips that entry") {
    val fs = FakeFileSystem()

    fs.writeAgent(
      "listperm-agent",
      """
      ---
      model: ollama/test-model
      permission:
        text-read:
          - allow
      ---
      System prompt.
      """
        .trimIndent(),
    )

    val config = loadAgentConfig("listperm-agent", allToolNames, agentsDir, fs)

    config.permissions shouldNotContainKey "text-read"
  }

  test("agent with invalid temperature value parses it as null") {
    val fs = FakeFileSystem()

    fs.writeAgent(
      "invalid-temp",
      """
      ---
      model: ollama/test-model
      temperature: not-a-number
      ---
      System prompt.
      """
        .trimIndent(),
    )

    val config = loadAgentConfig("invalid-temp", allToolNames, agentsDir, fs)

    config.temperature.shouldBeNull()
  }

  test("agent with non-boolean-string disable value treats agent as not disabled") {
    val fs = FakeFileSystem()

    fs.writeAgent(
      "maybe-disabled",
      """
      ---
      model: ollama/test-model
      disable: maybe
      ---
      System prompt.
      """
        .trimIndent(),
    )

    val config = loadAgentConfig("maybe-disabled", allToolNames, agentsDir, fs)

    config.disable shouldBe false
  }

  test("mcp block parses into mcpOverrides preserving source order") {
    val fs = FakeFileSystem()

    fs.writeAgent(
      "mcp-overrides",
      """
      ---
      model: ollama/test
      mcp:
        "git*": true
        github: false
      ---
      """
        .trimIndent(),
    )

    val config = loadAgentConfig("mcp-overrides", allToolNames, agentsDir, fs)

    config.mcpOverrides.toList() shouldBe listOf("git*" to true, "github" to false)
  }

  test("mcp block with non-boolean value throws AgentConfigException") {
    val fs = FakeFileSystem()

    fs.writeAgent(
      "mcp-bad-value",
      """
      ---
      model: ollama/test
      mcp:
        github: sometimes
      ---
      """
        .trimIndent(),
    )

    val ex = shouldThrow<AgentConfigException> { loadAgentConfig("mcp-bad-value", allToolNames, agentsDir, fs) }

    ex.message shouldContain "mcp"
    ex.message shouldContain "github"
  }

  test("mcp block with a non-scalar value throws AgentConfigException") {
    val fs = FakeFileSystem()

    fs.writeAgent(
      "mcp-list-value",
      """
      ---
      model: ollama/test
      mcp:
        github: [true, false]
      ---
      """
        .trimIndent(),
    )

    val ex = shouldThrow<AgentConfigException> { loadAgentConfig("mcp-list-value", allToolNames, agentsDir, fs) }

    ex.message shouldContain "mcp"
    ex.message shouldContain "github"
  }

  test("no mcp block results in empty mcpOverrides map") {
    val fs = FakeFileSystem()

    fs.writeAgent(
      "no-mcp",
      """
      ---
      model: ollama/test
      ---
      """
        .trimIndent(),
    )

    val config = loadAgentConfig("no-mcp", allToolNames, agentsDir, fs)

    config.mcpOverrides shouldBe emptyMap()
  }

  test("agent with disable as a YAML mapping treats agent as not disabled") {
    val fs = FakeFileSystem()

    fs.writeAgent(
      "map-disable",
      """
      ---
      model: ollama/test
      disable:
        reason: testing
      ---
      System prompt.
      """
        .trimIndent(),
    )

    val config = loadAgentConfig("map-disable", allToolNames, agentsDir, fs)

    config.disable shouldBe false
  }

  test("agent with temperature as a YAML mapping parses it as null") {
    val fs = FakeFileSystem()

    fs.writeAgent(
      "map-temperature",
      """
      ---
      model: ollama/test
      temperature:
        value: 0.5
      ---
      System prompt.
      """
        .trimIndent(),
    )

    val config = loadAgentConfig("map-temperature", allToolNames, agentsDir, fs)

    config.temperature.shouldBeNull()
  }

  test("agent with contextLength as a YAML mapping falls back to the default") {
    val fs = FakeFileSystem()

    fs.writeAgent(
      "map-context-length",
      """
      ---
      model: ollama/test
      contextLength:
        value: 65536
      ---
      System prompt.
      """
        .trimIndent(),
    )

    val config = loadAgentConfig("map-context-length", allToolNames, agentsDir, fs)

    config.contextLength shouldBe 131_072L
  }

  test("mcp block with a mapping value throws AgentConfigException") {
    val fs = FakeFileSystem()

    fs.writeAgent(
      "mcp-map-value",
      """
      ---
      model: ollama/test
      mcp:
        github:
          enabled: true
      ---
      """
        .trimIndent(),
    )

    val ex = shouldThrow<AgentConfigException> { loadAgentConfig("mcp-map-value", allToolNames, agentsDir, fs) }

    ex.message shouldContain "mcp"
    ex.message shouldContain "github"
  }
}
