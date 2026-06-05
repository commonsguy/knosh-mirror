package com.commonsware.knosh.agents

import com.commonsware.knosh.common.RuntimeContext
import de.infix.testBalloon.framework.core.testSuite
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.Dispatchers

val KnoshToolSetTest by testSuite {
  val toolSet = KnoshToolSet(Dispatchers.IO, RuntimeContext())

  test("knownToolNames contains all tool names") {
    val expected =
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

    toolSet.knownToolNames shouldBe expected
  }

  test("build returns a registry whose tool names match knownToolNames") {
    val registry = toolSet.build(minimalConfig())

    registry.tools.map { it.name }.toSet() shouldBe toolSet.knownToolNames
  }

  test("all tools are wrapped in PermissionCheckDecorator") {
    val registry = toolSet.build(minimalConfig())

    registry.tools.all { it is PermissionCheckDecorator<*, *> } shouldBe true
  }

  test("wrapped tools carry the agentConfig from build()") {
    val config = minimalConfig()
    val registry = toolSet.build(config)

    val textEdit = registry.tools.find { it.name == "text-edit" } as PermissionCheckDecorator<*, *>

    textEdit.agentConfig shouldBe config
  }

  test("build() with null allowedToolIds includes all tools") {
    val registry = toolSet.build(minimalConfig(), allowedToolIds = null)

    registry.tools shouldHaveSize toolSet.knownToolNames.size
  }

  test("build() with empty allowedToolIds returns empty registry") {
    val registry = toolSet.build(minimalConfig(), allowedToolIds = emptyList())

    registry.tools.shouldBeEmpty()
  }

  test("build() with single allowed tool ID returns registry with only that tool") {
    val registry = toolSet.build(minimalConfig(), allowedToolIds = listOf("text-read"))

    registry.tools shouldHaveSize 1
    registry.tools.single().name shouldBe "text-read"
  }

  test("build() with multiple allowed tool IDs returns only matching tools") {
    val registry = toolSet.build(minimalConfig(), allowedToolIds = listOf("text-read", "glob"))

    registry.tools shouldHaveSize 2
    registry.tools.map { it.name }.toSet() shouldBe setOf("text-read", "glob")
  }

  test("build() with unknown tool ID in allowedToolIds silently omits it") {
    val registry = toolSet.build(minimalConfig(), allowedToolIds = listOf("text-read", "nonexistent-tool"))

    registry.tools shouldHaveSize 1
    registry.tools.single().name shouldBe "text-read"
  }
}
