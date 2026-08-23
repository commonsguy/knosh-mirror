package com.commonsware.knosh.app

import com.commonsware.knosh.agents.AIAgentFactory
import com.commonsware.knosh.agents.McpSessions
import com.commonsware.knosh.common.RuntimeContext
import de.infix.testBalloon.framework.core.testSuite
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import okio.fakefilesystem.FakeFileSystem

private class TestPromptedCommand(private val sessions: McpSessions, private val onClose: () -> Unit) :
  PromptedCommand(interactive = false) {
  override suspend fun openMcpSessions(agentId: String, scope: CoroutineScope): McpSessions = sessions

  override suspend fun closeMcpSessions(sessions: McpSessions) {
    onClose()
  }

  suspend fun <T> exposedWithMcpSessions(agentId: String, scope: CoroutineScope, block: suspend (McpSessions) -> T): T =
    withMcpSessions(agentId, scope, block)
}

/** An empty [McpSessions], obtained via the real production path against an unconfigured (no `mcp:`) factory. */
private suspend fun emptyMcpSessions(scope: CoroutineScope): McpSessions =
  AIAgentFactory(scope, context = RuntimeContext(fileSystem = FakeFileSystem())).openMcpSessions()

val PromptedCommandTest by testSuite {
  test("withMcpSessions closes the session set after block succeeds") {
    val scope = CoroutineScope(SupervisorJob())
    var closed = false
    val command = TestPromptedCommand(emptyMcpSessions(scope), onClose = { closed = true })

    val result = command.exposedWithMcpSessions("test-agent", scope) { "ok" }

    result shouldBe "ok"
    closed shouldBe true

    scope.cancel()
  }

  test("withMcpSessions closes the session set when block throws") {
    val scope = CoroutineScope(SupervisorJob())
    var closed = false
    val command = TestPromptedCommand(emptyMcpSessions(scope), onClose = { closed = true })

    shouldThrow<IllegalStateException> {
      command.exposedWithMcpSessions("test-agent", scope) { throw IllegalStateException("boom") }
    }

    closed shouldBe true

    scope.cancel()
  }

  test("withMcpSessions passes the opened session set to the block") {
    val scope = CoroutineScope(SupervisorJob())
    val sessions = emptyMcpSessions(scope)
    val command = TestPromptedCommand(sessions, onClose = {})
    var received: McpSessions? = null

    command.exposedWithMcpSessions("test-agent", scope) { received = it }

    received shouldBe sessions

    scope.cancel()
  }

  test("defaultCloseMcpSessions closes the given session set") {
    val scope = CoroutineScope(SupervisorJob())
    val sessions = emptyMcpSessions(scope)

    defaultCloseMcpSessions(sessions)

    scope.cancel()
  }

  test("InternalPromptedCommand can be constructed with all defaults") {
    val command = InternalPromptedCommand()

    command.commandName.isNotBlank() shouldBe true
  }
}
