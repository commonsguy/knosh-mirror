package com.commonsware.koogler.agents

import ai.koog.agents.core.tools.SimpleTool
import ai.koog.agents.core.tools.annotations.LLMDescription
import ai.koog.serialization.typeToken
import de.infix.testBalloon.framework.core.testSuite
import io.kotest.matchers.shouldBe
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
}
