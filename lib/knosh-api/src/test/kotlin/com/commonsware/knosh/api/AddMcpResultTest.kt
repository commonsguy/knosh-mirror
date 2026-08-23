package com.commonsware.knosh.api

import com.commonsware.knosh.agents.McpServerSpec
import com.commonsware.knosh.common.RuntimeContext
import de.infix.testBalloon.framework.core.testSuite
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.types.shouldBeInstanceOf
import okio.fakefilesystem.FakeFileSystem

val AddMcpResultTest by testSuite {
  test("addMcpServer returns Success with the written path, name, entryJson, and replaced flag") {
    val fs = FakeFileSystem()
    val context = RuntimeContext(fileSystem = fs)

    val result = addMcpServer("ksrc", McpServerSpec(command = listOf("npx", "-y", "ksrc-mcp")), global = false, context)

    result.shouldBeInstanceOf<AddMcpResult.Success>()
    result.name shouldBe "ksrc"
    result.replaced shouldBe false
    result.entryJson shouldContain "ksrc-mcp"
    result.path shouldBe com.commonsware.knosh.agents.defaultLocalConfigFile(context)
  }

  test("addMcpServer sets replaced=true when --force replaces an existing entry") {
    val fs = FakeFileSystem()
    val context = RuntimeContext(fileSystem = fs)

    addMcpServer("ksrc", McpServerSpec(command = listOf("echo", "hi")), global = false, context)

    val result =
      addMcpServer("ksrc", McpServerSpec(command = listOf("echo", "bye")), global = false, context, force = true)

    result.shouldBeInstanceOf<AddMcpResult.Success>()
    result.replaced shouldBe true
  }

  test("addMcpServer targets the global config file when global=true") {
    val fs = FakeFileSystem()
    val context = RuntimeContext(fileSystem = fs)

    val result = addMcpServer("ksrc", McpServerSpec(command = listOf("npx", "-y", "ksrc-mcp")), global = true, context)

    result.shouldBeInstanceOf<AddMcpResult.Success>()
    result.path shouldBe com.commonsware.knosh.agents.defaultGlobalConfigFile(context)
  }

  test("addMcpServer maps a ConfigInitException to Failure with its message") {
    val fs = FakeFileSystem()
    val context = RuntimeContext(fileSystem = fs)

    addMcpServer("ksrc", McpServerSpec(command = listOf("echo", "hi")), global = false, context)

    val result = addMcpServer("ksrc", McpServerSpec(command = listOf("echo", "bye")), global = false, context)

    result.shouldBeInstanceOf<AddMcpResult.Failure>()
    result.message shouldContain "ksrc"
  }

  test("AddMcpResult.Failure carries a message") {
    val failure = AddMcpResult.Failure("boom")

    failure.message shouldBe "boom"
  }
}
