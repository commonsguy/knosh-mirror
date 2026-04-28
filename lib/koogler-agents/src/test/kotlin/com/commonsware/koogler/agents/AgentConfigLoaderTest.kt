package com.commonsware.koogler.agents

import de.infix.testBalloon.framework.core.testSuite
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.maps.shouldContainKey
import io.kotest.matchers.maps.shouldNotContainKey
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import java.nio.file.Files

val AgentConfigLoaderTest by testSuite {
  val agentsDir = Files.createTempDirectory("koogler-agent-test")

  fun writeAgent(id: String, content: String) {
    agentsDir.resolve("$id.md").toFile().writeText(content)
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
    val ex = shouldThrow<AgentConfigException> { loadAgentConfig("missing", allToolNames, agentsDir) }

    ex.message shouldContain "missing"
    ex.message shouldContain "not found"
  }

  test("malformed frontmatter YAML throws AgentConfigException mentioning malformed frontmatter") {
    writeAgent(
      "bad-yaml",
      """
      ---
      model: ollama/nemotron-3-nano:latest
      ---
      """
        .trimIndent(),
    )

    val ex = shouldThrow<AgentConfigException> { loadAgentConfig("bad-yaml", allToolNames, agentsDir) }

    ex.message shouldContain "malformed frontmatter"
    ex.message shouldNotContain "LinkedHashMap"
  }

  test("file with no frontmatter throws AgentConfigException mentioning frontmatter") {
    writeAgent("no-frontmatter", "Just a plain Markdown file with no YAML.")

    val ex = shouldThrow<AgentConfigException> { loadAgentConfig("no-frontmatter", allToolNames, agentsDir) }

    ex.message shouldContain "frontmatter"
  }

  test("missing model property throws AgentConfigException mentioning model") {
    writeAgent(
      "no-model",
      """
      ---
      temperature: 0.5
      ---
      """
        .trimIndent(),
    )

    val ex = shouldThrow<AgentConfigException> { loadAgentConfig("no-model", allToolNames, agentsDir) }

    ex.message shouldContain "model"
  }

  test("model without slash throws AgentConfigException mentioning model") {
    writeAgent(
      "no-slash",
      """
      ---
      model: nemotron-3-nano
      ---
      """
        .trimIndent(),
    )

    val ex = shouldThrow<AgentConfigException> { loadAgentConfig("no-slash", allToolNames, agentsDir) }

    ex.message shouldContain "model"
  }

  test("disable true throws AgentConfigException mentioning disabled") {
    writeAgent(
      "disabled",
      """
      ---
      model: ollama/test
      disable: true
      ---
      """
        .trimIndent(),
    )

    val ex = shouldThrow<AgentConfigException> { loadAgentConfig("disabled", allToolNames, agentsDir) }

    ex.message shouldContain "disabled"
  }

  test("minimal config with only model loads successfully") {
    writeAgent(
      "minimal",
      """
      ---
      model: ollama/nemotron-3-nano
      ---
      """
        .trimIndent(),
    )

    val config = loadAgentConfig("minimal", allToolNames, agentsDir)

    config.modelProvider shouldBe "ollama"
    config.modelName shouldBe "nemotron-3-nano"
    config.temperature.shouldBeNull()
    config.steps.shouldBeNull()
    config.disable shouldBe false
    config.permissions shouldBe emptyMap()
    config.systemPrompt shouldBe ""
  }

  test("all scalar properties are parsed correctly") {
    writeAgent(
      "full",
      """
      ---
      model: ollama/nemotron-3-nano
      temperature: 0.7
      steps: 20
      disable: false
      ---
      """
        .trimIndent(),
    )

    val config = loadAgentConfig("full", allToolNames, agentsDir)

    config.modelProvider shouldBe "ollama"
    config.modelName shouldBe "nemotron-3-nano"
    config.temperature shouldBe 0.7
    config.steps shouldBe 20
    config.disable shouldBe false
  }

  test("contextLength is parsed from YAML when present") {
    writeAgent(
      "with-context-length",
      """
      ---
      model: ollama/test
      contextLength: 65536
      ---
      """
        .trimIndent(),
    )

    val config = loadAgentConfig("with-context-length", allToolNames, agentsDir)

    config.contextLength shouldBe 65536L
  }

  test("contextLength defaults to 131072 when absent") {
    writeAgent(
      "no-context-length",
      """
      ---
      model: ollama/test
      ---
      """
        .trimIndent(),
    )

    val config = loadAgentConfig("no-context-length", allToolNames, agentsDir)

    config.contextLength shouldBe 131_072L
  }

  test("non-integer contextLength throws AgentConfigException mentioning contextLength") {
    writeAgent(
      "bad-context-length",
      """
      ---
      model: ollama/test
      contextLength: not-a-number
      ---
      """
        .trimIndent(),
    )

    val ex = shouldThrow<AgentConfigException> { loadAgentConfig("bad-context-length", allToolNames, agentsDir) }

    ex.message shouldContain "contextLength"
  }

  test("system prompt is extracted from Markdown body") {
    writeAgent(
      "with-prompt",
      """
      ---
      model: ollama/test
      ---
      You are a helpful assistant.
      """
        .trimIndent(),
    )

    val config = loadAgentConfig("with-prompt", allToolNames, agentsDir)

    config.systemPrompt shouldBe "You are a helpful assistant."
  }

  test("simple permissions become single-entry lists with wildcard pattern") {
    writeAgent(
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

    val config = loadAgentConfig("simple-perms", allToolNames, agentsDir)

    config.permissions shouldContainKey "text-edit"
    config.permissions["text-edit"] shouldBe listOf(ToolPermission("*", isAllowed = false))
    config.permissions["web-fetch"] shouldBe listOf(ToolPermission("*", isAllowed = true))
  }

  test("complex permissions preserve pattern order") {
    writeAgent(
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

    val config = loadAgentConfig("complex-perms", allToolNames, agentsDir)

    config.permissions["glob"] shouldBe
      listOf(
        ToolPermission("src/**", isAllowed = true),
        ToolPermission("build/**", isAllowed = false),
        ToolPermission("*", isAllowed = false),
      )
  }

  test("mixed simple and complex permissions both parse") {
    writeAgent(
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

    val config = loadAgentConfig("mixed-perms", allToolNames, agentsDir)

    config.permissions["text-edit"] shouldBe listOf(ToolPermission("*", isAllowed = false))
    config.permissions["glob"] shouldBe
      listOf(ToolPermission("src/**", isAllowed = true), ToolPermission("*", isAllowed = false))
    config.permissions["web-fetch"] shouldBe listOf(ToolPermission("*", isAllowed = false))
  }

  test("unknown tool names are filtered out of permission map") {
    writeAgent(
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

    // Only text-edit is in the known set passed to the loader; bash is absent.
    val config = loadAgentConfig("unknown-tool", setOf("text-edit"), agentsDir)

    config.permissions shouldNotContainKey "bash"
    config.permissions shouldContainKey "text-edit"
  }

  test("ask permission throws AgentConfigException mentioning ask and not supported") {
    writeAgent(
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

    val ex = shouldThrow<AgentConfigException> { loadAgentConfig("ask-perm", allToolNames, agentsDir) }

    ex.message shouldContain "ask"
    ex.message shouldContain "not supported"
  }

  test("invalid permission value throws AgentConfigException with value and tool name") {
    writeAgent(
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

    val ex = shouldThrow<AgentConfigException> { loadAgentConfig("bad-perm", allToolNames, agentsDir) }

    ex.message shouldContain "foobar"
    ex.message shouldContain "text-edit"
  }

  test("invalid permission value in complex entry throws AgentConfigException") {
    writeAgent(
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

    val ex = shouldThrow<AgentConfigException> { loadAgentConfig("bad-perm-complex", allToolNames, agentsDir) }

    ex.message shouldContain "foobar"
    ex.message shouldContain "glob"
  }

  test("external_directory entries are collected into externalDirectories map") {
    writeAgent(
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

    val config = loadAgentConfig("ext-dirs", allToolNames, agentsDir)
    val home = System.getProperty("user.home")

    config.externalDirectories["$home/projects/personal/*"] shouldBe true
    config.externalDirectories["$home/tmp/*"] shouldBe false
  }

  test("external_directory does not appear in tool permissions map") {
    writeAgent(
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

    val config = loadAgentConfig("ext-dirs-not-in-perms", allToolNames, agentsDir)
    val home = System.getProperty("user.home")

    config.permissions shouldNotContainKey "external_directory"
    config.permissions shouldContainKey "text-edit"
    config.externalDirectories["$home/projects/*"] shouldBe true
  }

  test("scalar external_directory value throws AgentConfigException") {
    writeAgent(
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

    val ex = shouldThrow<AgentConfigException> { loadAgentConfig("ext-dir-scalar", allToolNames, agentsDir) }

    ex.message shouldContain "external_directory"
  }

  test("no external_directory in YAML results in empty externalDirectories map") {
    writeAgent(
      "no-ext-dirs",
      """
      ---
      model: ollama/test
      ---
      """
        .trimIndent(),
    )

    val config = loadAgentConfig("no-ext-dirs", allToolNames, agentsDir)

    config.externalDirectories shouldBe emptyMap()
  }

  test("unknown frontmatter properties are ignored") {
    writeAgent(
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

    val config = loadAgentConfig("extra-props", allToolNames, agentsDir)

    config.modelProvider shouldBe "ollama"
    config.modelName shouldBe "test"
  }

  test("loadAgentConfig without agentsDir uses default path and throws for nonexistent agent") {
    val ex = shouldThrow<AgentConfigException> { loadAgentConfig("nonexistent-koogler-xyz-test-agent", allToolNames) }

    ex.message shouldContain "not found"
  }

  test("file with opening --- but no closing --- throws AgentConfigException mentioning frontmatter") {
    writeAgent(
      "unclosed-frontmatter",
      """
      ---
      model: ollama/test
      """
        .trimIndent(),
    )

    val ex = shouldThrow<AgentConfigException> { loadAgentConfig("unclosed-frontmatter", allToolNames, agentsDir) }

    ex.message shouldContain "frontmatter"
  }

  test("external_directory entry with null value throws AgentConfigException mentioning external_directory") {
    writeAgent(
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

    val ex = shouldThrow<AgentConfigException> { loadAgentConfig("null-ext-dir-value", allToolNames, agentsDir) }

    ex.message shouldContain "external_directory"
  }

  test("complex tool permission with null value throws AgentConfigException mentioning tool name") {
    writeAgent(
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

    val ex = shouldThrow<AgentConfigException> { loadAgentConfig("null-complex-perm", allToolNames, agentsDir) }

    ex.message shouldContain "glob"
  }

  test("description is null when not in frontmatter") {
    writeAgent(
      "no-desc",
      """
      ---
      model: ollama/nemotron-3-nano
      ---
      System prompt.
      """
        .trimIndent(),
    )

    val config = loadAgentConfig("no-desc", allToolNames, agentsDir)

    config.description.shouldBeNull()
  }

  test("description is parsed from frontmatter") {
    writeAgent(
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

    val config = loadAgentConfig("has-desc", allToolNames, agentsDir)

    config.description shouldBe "Does something useful"
  }

  test("agent with temperature in frontmatter parses temperature correctly") {
    writeAgent(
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

    val config = loadAgentConfig("temp-agent", allToolNames, agentsDir)

    config.temperature shouldBe 0.7
  }

  test("agent with steps in frontmatter parses steps correctly") {
    writeAgent(
      "steps-agent",
      """
      ---
      model: ollama/test-model
      steps: 10
      ---
      System prompt.
      """
        .trimIndent(),
    )

    val config = loadAgentConfig("steps-agent", allToolNames, agentsDir)

    config.steps shouldBe 10
  }

  test("agent with contextLength in frontmatter parses contextLength correctly") {
    writeAgent(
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

    val config = loadAgentConfig("ctx-agent", allToolNames, agentsDir)

    config.contextLength shouldBe 65536L
  }

  test("agent with non-literal disable field treats disable as false") {
    writeAgent(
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

    val config = loadAgentConfig("nondisable-agent", allToolNames, agentsDir)

    config.disable shouldBe false
  }

  test("agent with model as YAML map throws AgentConfigException mentioning model") {
    writeAgent(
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

    val ex = shouldThrow<AgentConfigException> { loadAgentConfig("mapmodel-agent", allToolNames, agentsDir) }

    ex.message shouldContain "model"
  }

  test("agent with YAML list as tool permission value silently skips that entry") {
    writeAgent(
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

    val config = loadAgentConfig("listperm-agent", allToolNames, agentsDir)

    config.permissions shouldNotContainKey "text-read"
  }

  test("agent with invalid temperature value parses it as null") {
    writeAgent(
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

    val config = loadAgentConfig("invalid-temp", allToolNames, agentsDir)

    config.temperature.shouldBeNull()
  }

  test("agent with invalid steps value parses it as null") {
    writeAgent(
      "invalid-steps",
      """
      ---
      model: ollama/test-model
      steps: not-a-number
      ---
      System prompt.
      """
        .trimIndent(),
    )

    val config = loadAgentConfig("invalid-steps", allToolNames, agentsDir)

    config.steps.shouldBeNull()
  }
}
