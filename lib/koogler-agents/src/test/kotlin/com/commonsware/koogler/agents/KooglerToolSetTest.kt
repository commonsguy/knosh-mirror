package com.commonsware.koogler.agents

import de.infix.testBalloon.framework.core.testSuite
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import kotlinx.coroutines.Dispatchers

val KooglerToolSetTest by testSuite {
  val toolSet = KooglerToolSet(Dispatchers.IO)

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

  test("path-receiving tools are wrapped in PermissionToolDecorator") {
    val unwrapped = setOf("get-working-directory", "web-fetch")
    val registry = toolSet.build(minimalConfig())

    val pathTools = registry.tools.filter { it.name !in unwrapped }

    pathTools.all { it is PermissionToolDecorator<*, *> } shouldBe true
  }

  test("GetWorkingDirectoryTool is not wrapped") {
    val registry = toolSet.build(minimalConfig())

    val tool = registry.tools.find { it.name == "get-working-directory" }

    tool shouldNotBe null
    (tool is PermissionToolDecorator<*, *>) shouldBe false
  }

  test("WebFetchTool is not wrapped") {
    val registry = toolSet.build(minimalConfig())

    val tool = registry.tools.find { it.name == "web-fetch" }

    tool shouldNotBe null
    (tool is PermissionToolDecorator<*, *>) shouldBe false
  }

  test("wrapped tools carry the agentConfig from build()") {
    val config = minimalConfig()
    val registry = toolSet.build(config)

    val textEdit = registry.tools.find { it.name == "text-edit" } as PermissionToolDecorator<*, *>

    textEdit.agentConfig shouldBe config
  }
}
