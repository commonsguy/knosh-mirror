package com.commonsware.koogler.agents

import ai.koog.agents.core.tools.SimpleTool
import ai.koog.agents.core.tools.ToolException
import ai.koog.agents.core.tools.annotations.LLMDescription
import ai.koog.serialization.typeToken
import com.commonsware.koogler.tools.HasFilesystemPaths
import de.infix.testBalloon.framework.core.testSuite
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import kotlinx.serialization.Serializable

// StubTool extends SimpleTool (which is Tool<Args, String>) so it can be
// passed to PermissionToolDecorator<Args, String> without an explicit type argument.
private class StubTool :
  SimpleTool<StubTool.Args>(argsType = typeToken<Args>(), name = "stub-tool", description = "stub description") {
  @Serializable data class Args(@property:LLMDescription("unused") val value: String)

  var lastArgs: Args? = null
  var returnValue = "stub result"

  override suspend fun execute(args: Args): String {
    lastArgs = args
    return returnValue
  }
}

private class PathStubTool :
  SimpleTool<PathStubTool.Args>(
    argsType = typeToken<Args>(),
    name = "path-stub-tool",
    description = "path stub description",
  ) {
  @Serializable
  data class Args(@property:LLMDescription("path") val path: String) : HasFilesystemPaths {
    override fun getFilesystemPaths(): List<String> = listOf(path)
  }

  override suspend fun execute(args: Args): String = "ok"
}

private fun configWithAllowedPrefix(prefix: String) =
  AgentConfig(
    modelProvider = "ollama",
    modelName = "test",
    contextLength = 131_072L,
    temperature = null,
    steps = null,
    disable = false,
    permissions = emptyMap(),
    externalDirectories = mapOf("$prefix/**" to true),
    systemPrompt = "",
  )

internal fun minimalConfig() =
  AgentConfig(
    modelProvider = "ollama",
    modelName = "test",
    contextLength = 131_072L,
    temperature = null,
    steps = null,
    disable = false,
    permissions = emptyMap(),
    externalDirectories = emptyMap(),
    systemPrompt = "",
  )

val PermissionToolDecoratorTest by testSuite {
  test("execute delegates to wrapped tool") {
    val stub = StubTool()
    val tool = PermissionToolDecorator(stub, minimalConfig())
    val args = StubTool.Args("hello")

    val result = tool.execute(args)

    stub.lastArgs shouldBe args
    result shouldBe "stub result"
  }

  test("agentConfig is the config passed at construction") {
    val stub = StubTool()
    val config = minimalConfig()

    val tool = PermissionToolDecorator(stub, config)

    tool.agentConfig shouldBe config
  }

  test("name matches the wrapped tool") {
    val stub = StubTool()
    val tool = PermissionToolDecorator(stub, minimalConfig())

    tool.name shouldBe "stub-tool"
  }

  test("descriptor is the wrapped tool's descriptor") {
    val stub = StubTool()
    val tool = PermissionToolDecorator(stub, minimalConfig())

    tool.descriptor shouldBe stub.descriptor
  }

  test("execute calls fail() when path is denied") {
    val stub = PathStubTool()
    val tool = PermissionToolDecorator(stub, configWithAllowedPrefix("/allowed"))

    shouldThrow<ToolException.ValidationFailure> { tool.execute(PathStubTool.Args("/denied/file.kt")) }
      .message shouldContain "/denied/file.kt"
  }

  test("execute delegates when path is allowed") {
    val stub = PathStubTool()
    val tool = PermissionToolDecorator(stub, configWithAllowedPrefix("/allowed"))

    val result = tool.execute(PathStubTool.Args("/allowed/file.kt"))

    result shouldBe "ok"
  }

  test("execute delegates when args does not implement HasFilesystemPaths") {
    val stub = StubTool()
    val tool = PermissionToolDecorator(stub, minimalConfig())

    val result = tool.execute(StubTool.Args("hello"))

    result shouldBe "stub result"
  }

  // ── tool permission: no-path tool ─────────────────────────────────────────

  test("no-path tool blocked by deny-all rule fails") {
    val stub = StubTool()
    val config =
      AgentConfig(
        modelProvider = "ollama",
        modelName = "test",
        contextLength = 131_072L,
        temperature = null,
        steps = null,
        disable = false,
        permissions = mapOf("stub-tool" to listOf(ToolPermission("*", isAllowed = false))),
        externalDirectories = emptyMap(),
        systemPrompt = "",
      )
    val tool = PermissionToolDecorator(stub, config)

    shouldThrow<ToolException.ValidationFailure> { tool.execute(StubTool.Args("hello")) }.message shouldContain
      "stub-tool"
  }

  test("no-path tool allowed by allow-all rule delegates") {
    val stub = StubTool()
    val config =
      AgentConfig(
        modelProvider = "ollama",
        modelName = "test",
        contextLength = 131_072L,
        temperature = null,
        steps = null,
        disable = false,
        permissions = mapOf("stub-tool" to listOf(ToolPermission("*", isAllowed = true))),
        externalDirectories = emptyMap(),
        systemPrompt = "",
      )
    val tool = PermissionToolDecorator(stub, config)

    val result = tool.execute(StubTool.Args("hello"))

    result shouldBe "stub result"
  }

  // ── tool permission: path-bearing tool ────────────────────────────────────

  test("path-bearing tool blocked by tool permission fails") {
    val stub = PathStubTool()
    val config =
      AgentConfig(
        modelProvider = "ollama",
        modelName = "test",
        contextLength = 131_072L,
        temperature = null,
        steps = null,
        disable = false,
        permissions =
          mapOf(
            "path-stub-tool" to
              listOf(ToolPermission("*", isAllowed = true), ToolPermission("/denied/**", isAllowed = false))
          ),
        externalDirectories = mapOf("/**" to true),
        systemPrompt = "",
      )
    val tool = PermissionToolDecorator(stub, config)

    shouldThrow<ToolException.ValidationFailure> { tool.execute(PathStubTool.Args("/denied/file.kt")) }
      .message shouldContain "/denied/file.kt"
  }

  test("path-bearing tool allowed by tool permission delegates") {
    val stub = PathStubTool()
    val config =
      AgentConfig(
        modelProvider = "ollama",
        modelName = "test",
        contextLength = 131_072L,
        temperature = null,
        steps = null,
        disable = false,
        permissions = mapOf("path-stub-tool" to listOf(ToolPermission("*", isAllowed = true))),
        externalDirectories = mapOf("/any/**" to true),
        systemPrompt = "",
      )
    val tool = PermissionToolDecorator(stub, config)

    val result = tool.execute(PathStubTool.Args("/any/file.kt"))

    result shouldBe "ok"
  }

  test("external directory check runs before tool permission check") {
    val stub = PathStubTool()
    val config =
      AgentConfig(
        modelProvider = "ollama",
        modelName = "test",
        contextLength = 131_072L,
        temperature = null,
        steps = null,
        disable = false,
        permissions = mapOf("path-stub-tool" to listOf(ToolPermission("*", isAllowed = false))),
        externalDirectories = mapOf("/allowed/**" to true),
        systemPrompt = "",
      )
    val tool = PermissionToolDecorator(stub, config)

    shouldThrow<ToolException.ValidationFailure> { tool.execute(PathStubTool.Args("/denied/file.kt")) }
      .message shouldContain "Path not permitted"
  }
}
