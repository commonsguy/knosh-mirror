package com.commonsware.knosh.common

import de.infix.testBalloon.framework.core.testSuite
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.maps.shouldBeEmpty
import io.kotest.matchers.maps.shouldContainKey
import io.kotest.matchers.maps.shouldNotContainKey
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import net.mamoe.yamlkt.Yaml

private fun yamlMap(yaml: String) = Yaml.decodeYamlMapFromString(yaml)

val PermissionsParserTest by testSuite {
  val home = System.getProperty("user.home")

  // ── parsePermissionsYaml: empty / absent ───────────────────────────────────

  test("no permission key returns empty PermissionsSpec") {
    val spec = parsePermissionsYaml("Source", null, yamlMap("model: ollama/x"))

    spec.permissions.shouldBeEmpty()
    spec.externalDirectories.shouldBeEmpty()
  }

  test("empty permission block returns empty PermissionsSpec") {
    val spec = parsePermissionsYaml("Source", null, yamlMap("permission: {}"))

    spec.permissions.shouldBeEmpty()
    spec.externalDirectories.shouldBeEmpty()
  }

  // ── parsePermissionsYaml: simple allow/deny ────────────────────────────────

  test("simple allow rule produces single wildcard ToolPermission with isAllowed=true") {
    val spec = parsePermissionsYaml("Source", setOf("glob"), yamlMap("permission:\n  glob: allow"))

    spec.permissions["glob"] shouldBe listOf(ToolPermission("*", isAllowed = true))
  }

  test("simple deny rule produces single wildcard ToolPermission with isAllowed=false") {
    val spec = parsePermissionsYaml("Source", setOf("text-write"), yamlMap("permission:\n  text-write: deny"))

    spec.permissions["text-write"] shouldBe listOf(ToolPermission("*", isAllowed = false))
  }

  // ── parsePermissionsYaml: pattern rules ────────────────────────────────────

  test("complex pattern rules are preserved in declaration order") {
    val yaml =
      """
      permission:
        glob:
          "src/**": allow
          "*": deny
      """
        .trimIndent()
    val spec = parsePermissionsYaml("Source", setOf("glob"), yamlMap(yaml))

    spec.permissions["glob"] shouldBe
      listOf(ToolPermission("src/**", isAllowed = true), ToolPermission("*", isAllowed = false))
  }

  // ── parsePermissionsYaml: external_directory ───────────────────────────────

  test("external_directory entries do not appear in permissions map") {
    val yaml =
      """
      permission:
        external_directory:
          "~/projects/**": allow
          "*": deny
        text-write: allow
      """
        .trimIndent()
    val spec = parsePermissionsYaml("Source", setOf("text-write"), yamlMap(yaml))

    spec.permissions shouldNotContainKey "external_directory"
    spec.permissions shouldContainKey "text-write"
  }

  test("external_directory tilde patterns are expanded to home directory") {
    val yaml =
      """
      permission:
        external_directory:
          "~/projects/**": allow
      """
        .trimIndent()
    val spec = parsePermissionsYaml("Source", null, yamlMap(yaml))

    spec.externalDirectories shouldContainKey "$home/projects/**"
  }

  test("external_directory allow value stores true") {
    val yaml =
      """
      permission:
        external_directory:
          "/tmp/**": allow
      """
        .trimIndent()
    val spec = parsePermissionsYaml("Source", null, yamlMap(yaml))

    spec.externalDirectories["/tmp/**"] shouldBe true
  }

  test("external_directory deny value stores false") {
    val yaml =
      """
      permission:
        external_directory:
          "/tmp/**": deny
      """
        .trimIndent()
    val spec = parsePermissionsYaml("Source", null, yamlMap(yaml))

    spec.externalDirectories["/tmp/**"] shouldBe false
  }

  // ── parsePermissionsYaml: knownToolNames filtering ─────────────────────────

  test("unknown tool names are filtered when knownToolNames is provided") {
    val yaml =
      """
      permission:
        text-edit: allow
        bash: deny
      """
        .trimIndent()
    val spec = parsePermissionsYaml("Source", setOf("text-edit"), yamlMap(yaml))

    spec.permissions shouldContainKey "text-edit"
    spec.permissions shouldNotContainKey "bash"
  }

  test("all tool names are accepted when knownToolNames is null") {
    val yaml =
      """
      permission:
        bash: allow
        text-edit: deny
      """
        .trimIndent()
    val spec = parsePermissionsYaml("Source", null, yamlMap(yaml))

    spec.permissions shouldContainKey "bash"
    spec.permissions shouldContainKey "text-edit"
  }

  // ── parsePermissionsYaml: error cases ─────────────────────────────────────

  test("ask permission value throws PermissionsParseException mentioning ask and not supported") {
    val yaml =
      """
      permission:
        glob: ask
      """
        .trimIndent()
    val ex = shouldThrow<PermissionsParseException> { parsePermissionsYaml("Source", null, yamlMap(yaml)) }

    ex.message shouldContain "ask"
    ex.message shouldContain "not supported"
  }

  test("invalid permission value throws PermissionsParseException mentioning the value and tool name") {
    val yaml =
      """
      permission:
        glob: maybe
      """
        .trimIndent()
    val ex = shouldThrow<PermissionsParseException> { parsePermissionsYaml("Source", null, yamlMap(yaml)) }

    ex.message shouldContain "maybe"
    ex.message shouldContain "glob"
  }

  test("source string appears in error message") {
    val yaml =
      """
      permission:
        glob: bad
      """
        .trimIndent()
    val ex = shouldThrow<PermissionsParseException> { parsePermissionsYaml("Agent 'my-agent'", null, yamlMap(yaml)) }

    ex.message shouldContain "my-agent"
  }

  test("external_directory non-map value throws PermissionsParseException") {
    val yaml =
      """
      permission:
        external_directory: allow
      """
        .trimIndent()
    shouldThrow<PermissionsParseException> { parsePermissionsYaml("Source", null, yamlMap(yaml)) }
  }

  // ── defensive branch coverage: non-literal keys and values ────────────────

  test("null YAML key in permission block is silently skipped") {
    val yaml = "permission:\n  ~: allow"
    val spec = parsePermissionsYaml("Source", null, yamlMap(yaml))

    spec.permissions.shouldBeEmpty()
  }

  test("list value for tool name hits else branch and is silently ignored") {
    val yaml = "permission:\n  glob: [allow, deny]"
    val spec = parsePermissionsYaml("Source", setOf("glob"), yamlMap(yaml))

    spec.permissions.shouldBeEmpty()
  }

  test("non-literal value in external_directory pattern throws PermissionsParseException") {
    val yaml =
      """
      permission:
        external_directory:
          "/tmp/**": [allow]
      """
        .trimIndent()
    shouldThrow<PermissionsParseException> { parsePermissionsYaml("Source", null, yamlMap(yaml)) }
  }

  test("non-literal value in pattern permission throws PermissionsParseException") {
    val yaml =
      """
      permission:
        glob:
          "src/**": [allow]
      """
        .trimIndent()
    shouldThrow<PermissionsParseException> { parsePermissionsYaml("Source", setOf("glob"), yamlMap(yaml)) }
  }
}
