package com.commonsware.knosh.agents

import ai.koog.agents.core.tools.SimpleTool
import ai.koog.agents.core.tools.ToolException
import ai.koog.agents.core.tools.annotations.LLMDescription
import ai.koog.serialization.typeToken
import com.commonsware.knosh.common.ToolPermission
import com.commonsware.knosh.tools.HasFilesystemPaths
import com.commonsware.knosh.tools.LoggableContent
import de.infix.testBalloon.framework.core.testSuite
import dev.shivathapaa.logger.api.LogLevel
import dev.shivathapaa.logger.api.LoggerFactory
import dev.shivathapaa.logger.core.LoggerConfig
import dev.shivathapaa.logger.sink.TestSink
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import kotlinx.serialization.Serializable
import okio.Path.Companion.toPath

// Custom exception to avoid detekt's TooGenericExceptionThrown violation
private class DiskFullException(message: String) : Exception(message)

private class NullMessageException : Exception(null as String?)

// StubTool extends SimpleTool (which is Tool<Args, String>) so it can be
// passed to AgentToolDecorator<Args, String> without an explicit type argument.
private open class StubTool :
  SimpleTool<StubTool.Args>(argsType = typeToken<Args>(), name = "stub-tool", description = "stub description") {
  @Serializable
  data class Args(@property:LLMDescription("unused") val value: String) : LoggableContent {
    override fun logContent(truncateLongFields: Boolean): String = "Args(value=$value)"
  }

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
    disable = false,
    permissions = emptyMap(),
    externalDirectories = emptyMap(),
    systemPrompt = "",
  )

private fun configWithToolPermissions(permissions: Map<String, List<ToolPermission>>) =
  AgentConfig(
    modelProvider = "ollama",
    modelName = "test",
    contextLength = 131_072L,
    temperature = null,
    disable = false,
    permissions = permissions,
    externalDirectories = emptyMap(),
    systemPrompt = "",
  )

private fun installTestSink(): TestSink {
  val sink = TestSink()
  LoggerFactory.install(LoggerConfig.Builder().minLevel(LogLevel.INFO).addSink(sink).build())
  return sink
}

val PermissionCheckDecoratorTest by testSuite {
  test("execute delegates to wrapped tool") {
    val stub = StubTool()
    val tool = PermissionCheckDecorator(stub, minimalConfig())
    val args = StubTool.Args("hello")

    val result = tool.execute(args)

    stub.lastArgs shouldBe args
    result shouldBe "stub result"
  }

  test("name matches the wrapped tool") {
    val stub = StubTool()
    val tool = PermissionCheckDecorator(stub, minimalConfig())

    tool.name shouldBe "stub-tool"
  }

  test("descriptor is the wrapped tool's descriptor") {
    val stub = StubTool()
    val tool = PermissionCheckDecorator(stub, minimalConfig())

    tool.descriptor shouldBe stub.descriptor
  }

  test("execute calls fail() when path is denied") {
    val stub = PathStubTool()
    val tool = PermissionCheckDecorator(stub, configWithAllowedPrefix("/allowed"))

    shouldThrow<ToolException.ValidationFailure> { tool.execute(PathStubTool.Args("/denied/file.kt")) }
      .message shouldContain "/denied/file.kt"
  }

  test("execute delegates when path is allowed") {
    val stub = PathStubTool()
    val tool = PermissionCheckDecorator(stub, configWithAllowedPrefix("/allowed"))

    val result = tool.execute(PathStubTool.Args("/allowed/file.kt"))

    result shouldBe "ok"
  }

  test("execute delegates when args does not implement HasFilesystemPaths") {
    val stub = StubTool()
    val tool = PermissionCheckDecorator(stub, minimalConfig())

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
        disable = false,
        permissions = mapOf("stub-tool" to listOf(ToolPermission("*", isAllowed = false))),
        externalDirectories = emptyMap(),
        systemPrompt = "",
      )
    val tool = PermissionCheckDecorator(stub, config)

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
        disable = false,
        permissions = mapOf("stub-tool" to listOf(ToolPermission("*", isAllowed = true))),
        externalDirectories = emptyMap(),
        systemPrompt = "",
      )
    val tool = PermissionCheckDecorator(stub, config)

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
        disable = false,
        permissions =
          mapOf(
            "path-stub-tool" to
              listOf(ToolPermission("*", isAllowed = true), ToolPermission("/denied/**", isAllowed = false))
          ),
        externalDirectories = mapOf("/**" to true),
        systemPrompt = "",
      )
    val tool = PermissionCheckDecorator(stub, config)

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
        disable = false,
        permissions = mapOf("path-stub-tool" to listOf(ToolPermission("*", isAllowed = true))),
        externalDirectories = mapOf("/any/**" to true),
        systemPrompt = "",
      )
    val tool = PermissionCheckDecorator(stub, config)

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
        disable = false,
        permissions = mapOf("path-stub-tool" to listOf(ToolPermission("*", isAllowed = false))),
        externalDirectories = mapOf("/allowed/**" to true),
        systemPrompt = "",
      )
    val tool = PermissionCheckDecorator(stub, config)

    shouldThrow<ToolException.ValidationFailure> { tool.execute(PathStubTool.Args("/denied/file.kt")) }
      .message shouldContain "Path not permitted"
  }

  // ── containment / traversal ─────────────────────────────────────────────────

  test("path-bearing tool traversal escaping workingDir is denied") {
    val stub = PathStubTool()
    val tool = PermissionCheckDecorator(stub, minimalConfig(), workingDir = "/work".toPath())

    shouldThrow<ToolException.ValidationFailure> { tool.execute(PathStubTool.Args("../../etc/passwd")) }
      .message shouldContain "Path not permitted"
  }

  test("path-bearing tool relative path inside workingDir is allowed") {
    val stub = PathStubTool()
    val tool = PermissionCheckDecorator(stub, minimalConfig(), workingDir = "/work".toPath())

    val result = tool.execute(PathStubTool.Args("src/main/Foo.kt"))

    result shouldBe "ok"
  }

  test("relative per-tool pattern is evaluated against the injected workingDir, not user.dir") {
    val stub = PathStubTool()
    val permissions =
      mapOf(
        "path-stub-tool" to listOf(ToolPermission("*", isAllowed = false), ToolPermission("src/*", isAllowed = true))
      )
    val tool = PermissionCheckDecorator(stub, configWithToolPermissions(permissions), workingDir = "/work".toPath())

    val result = tool.execute(PathStubTool.Args("/work/src/main/Foo.kt"))

    result shouldBe "ok"
  }

  // ── logging ───────────────────────────────────────────────────────────────

  test("execute logs an INFO event with the tool name after successful execution") {
    val sink = installTestSink()
    val stub = StubTool()
    val tool = PermissionCheckDecorator(stub, minimalConfig(), logFullToolCalls = true)

    tool.execute(StubTool.Args("hello"))

    sink.hasLevel(LogLevel.INFO) shouldBe true
    sink.messagesWithLevel(LogLevel.INFO).first() shouldContain "stub-tool"
  }

  test("execute logs args and result when logFullToolCalls is true") {
    val sink = installTestSink()
    val stub = StubTool()
    stub.returnValue = "the result"
    val tool = PermissionCheckDecorator(stub, minimalConfig(), logFullToolCalls = true)

    tool.execute(StubTool.Args("my-arg"))

    val event = sink.events.first { it.level == LogLevel.INFO }
    val argsAttr = event.attributes.get("args")?.toString().orEmpty()
    val resultAttr = event.attributes.get("result")?.toString().orEmpty()
    argsAttr shouldContain "my-arg"
    resultAttr shouldContain "the result"
  }

  test("execute logs prefix and redacted marker when logFullToolCalls is false and result is long") {
    val sink = installTestSink()
    val stub = StubTool()
    stub.returnValue = "a".repeat(300)
    val tool = PermissionCheckDecorator(stub, minimalConfig(), logFullToolCalls = false)

    tool.execute(StubTool.Args("hello"))

    val event = sink.events.first { it.level == LogLevel.INFO }
    val resultAttr = event.attributes.get("result")?.toString().orEmpty()
    resultAttr shouldContain "a".repeat(80)
    resultAttr shouldContain "<redacted: 300 chars>"
    resultAttr shouldNotContain "a".repeat(300)
  }

  test("execute logs full result when logFullToolCalls is false but result is short") {
    val sink = installTestSink()
    val stub = StubTool()
    stub.returnValue = "short"
    val tool = PermissionCheckDecorator(stub, minimalConfig(), logFullToolCalls = false)

    tool.execute(StubTool.Args("hello"))

    val event = sink.events.first { it.level == LogLevel.INFO }
    val resultAttr = event.attributes.get("result")?.toString().orEmpty()
    resultAttr shouldContain "short"
  }

  test("execute logs args using toString() when args does not implement LoggableContent") {
    val sink = installTestSink()
    val stub = PathStubTool()
    val tool = PermissionCheckDecorator(stub, configWithAllowedPrefix("/tmp"), logFullToolCalls = true)

    tool.execute(PathStubTool.Args("/tmp/file.kt"))

    val event = sink.events.first { it.level == LogLevel.INFO }
    val argsAttr = event.attributes.get("args")?.toString().orEmpty()
    argsAttr shouldContain "Args("
    argsAttr shouldContain "/tmp/file.kt"
  }

  test("execute wraps non-ToolException as KnoshToolException") {
    val cause = DiskFullException("disk exploded")
    val stub =
      object : StubTool() {
        override suspend fun execute(args: Args): String = throw cause
      }
    val tool = PermissionCheckDecorator(stub, minimalConfig())

    val ex = shouldThrow<KnoshToolException> { tool.execute(StubTool.Args("hello")) }
    ex.cause shouldBe cause
    ex.message shouldContain "stub-tool"
  }

  test("execute does not wrap ToolException.ValidationFailure") {
    val stub =
      object : StubTool() {
        override suspend fun execute(args: Args): String = throw ToolException.ValidationFailure("validation failed")
      }
    val tool = PermissionCheckDecorator(stub, minimalConfig())

    shouldThrow<ToolException.ValidationFailure> { tool.execute(StubTool.Args("hello")) }
  }

  test("execute wraps non-ToolException from wrapped tool as KnoshToolException") {
    val throwingStub =
      object : StubTool() {
        override suspend fun execute(args: Args): String = throw DiskFullException("disk full")
      }
    val tool = PermissionCheckDecorator(throwingStub, minimalConfig())

    shouldThrow<KnoshToolException> { tool.execute(StubTool.Args("x")) }.message shouldContain "disk full"
  }

  test("execute truncates result at first newline when logFullToolCalls is false") {
    val sink = installTestSink()
    val stub = StubTool()
    stub.returnValue = "first line\nsecond line"
    val tool = PermissionCheckDecorator(stub, minimalConfig(), logFullToolCalls = false)

    tool.execute(StubTool.Args("hello"))

    val event = sink.events.first { it.level == LogLevel.INFO }
    val resultAttr = event.attributes.get("result")?.toString().orEmpty()
    resultAttr shouldContain "first line<redacted: 22 chars>"
    resultAttr shouldNotContain "second line"
  }

  test("execute truncates result at min(newline, prefix) when result is both long and multiline") {
    val sink = installTestSink()
    val stub = StubTool()
    stub.returnValue = "a".repeat(100) + "\n" + "b".repeat(100)
    val tool = PermissionCheckDecorator(stub, minimalConfig(), logFullToolCalls = false)

    tool.execute(StubTool.Args("hello"))

    val event = sink.events.first { it.level == LogLevel.INFO }
    val resultAttr = event.attributes.get("result")?.toString().orEmpty()
    resultAttr shouldContain "<redacted: 201 chars>"
    resultAttr shouldNotContain "b".repeat(100)
  }

  test("execute wraps exception with null message using class simpleName in KnoshToolException") {
    val stub =
      object : StubTool() {
        override suspend fun execute(args: Args): String = throw NullMessageException()
      }
    val tool = PermissionCheckDecorator(stub, minimalConfig())

    val ex = shouldThrow<KnoshToolException> { tool.execute(StubTool.Args("hello")) }

    ex.message shouldContain "NullMessageException"
  }

  // ── command permission checks ─────────────────────────────────────────────

  test("no-path tool blocked by command deny rule even when agent has no permissions") {
    val stub = StubTool()
    val commandPermissions = mapOf("stub-tool" to listOf(ToolPermission("*", isAllowed = false)))
    val tool = PermissionCheckDecorator(stub, minimalConfig(), commandPermissions = commandPermissions)

    shouldThrow<ToolException.ValidationFailure> { tool.execute(StubTool.Args("hello")) }.message shouldContain
      "stub-tool"
  }

  test("no-path tool allowed when both agent and command allow") {
    val stub = StubTool()
    val agentConfig =
      AgentConfig(
        modelProvider = "ollama",
        modelName = "test",
        contextLength = 131_072L,
        temperature = null,
        disable = false,
        permissions = mapOf("stub-tool" to listOf(ToolPermission("*", isAllowed = true))),
        externalDirectories = emptyMap(),
        systemPrompt = "",
      )
    val commandPermissions = mapOf("stub-tool" to listOf(ToolPermission("*", isAllowed = true)))
    val tool = PermissionCheckDecorator(stub, agentConfig, commandPermissions = commandPermissions)

    tool.execute(StubTool.Args("hello")) shouldBe "stub result"
  }

  test("path-bearing tool blocked by command path rule even when agent allows") {
    val stub = PathStubTool()
    val agentConfig =
      AgentConfig(
        modelProvider = "ollama",
        modelName = "test",
        contextLength = 131_072L,
        temperature = null,
        disable = false,
        permissions = mapOf("path-stub-tool" to listOf(ToolPermission("*", isAllowed = true))),
        externalDirectories = mapOf("/**" to true),
        systemPrompt = "",
      )
    val commandPermissions =
      mapOf(
        "path-stub-tool" to
          listOf(ToolPermission("*", isAllowed = true), ToolPermission("/denied/**", isAllowed = false))
      )
    val tool = PermissionCheckDecorator(stub, agentConfig, commandPermissions = commandPermissions)

    shouldThrow<ToolException.ValidationFailure> { tool.execute(PathStubTool.Args("/denied/file.kt")) }
      .message shouldContain "/denied/file.kt"
  }

  test("path-bearing tool blocked by command externalDirectories even when agent allows") {
    val stub = PathStubTool()
    val agentConfig =
      AgentConfig(
        modelProvider = "ollama",
        modelName = "test",
        contextLength = 131_072L,
        temperature = null,
        disable = false,
        permissions = emptyMap(),
        externalDirectories = mapOf("/allowed/**" to true),
        systemPrompt = "",
      )
    val commandExtDirs = mapOf("/allowed/**" to false)
    val tool = PermissionCheckDecorator(stub, agentConfig, commandExternalDirectories = commandExtDirs)

    shouldThrow<ToolException.ValidationFailure> { tool.execute(PathStubTool.Args("/allowed/file.kt")) }
  }

  test("path-bearing tool allowed by command externalDirectories proceeds normally") {
    val stub = PathStubTool()
    val agentConfig = configWithAllowedPrefix("/allowed")
    val commandExtDirs = mapOf("/allowed/**" to true)
    val tool = PermissionCheckDecorator(stub, agentConfig, commandExternalDirectories = commandExtDirs)

    val result = tool.execute(PathStubTool.Args("/allowed/file.kt"))

    result shouldBe "ok"
  }

  test("empty command permissions do not affect execution") {
    val stub = StubTool()
    val tool =
      PermissionCheckDecorator(
        stub,
        minimalConfig(),
        commandPermissions = emptyMap(),
        commandExternalDirectories = emptyMap(),
      )

    tool.execute(StubTool.Args("hello")) shouldBe "stub result"
  }
}
