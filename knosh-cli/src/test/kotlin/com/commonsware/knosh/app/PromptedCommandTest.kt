package com.commonsware.knosh.app

import com.commonsware.knosh.agents.AIAgentFactory
import com.commonsware.knosh.agents.McpSessionSet
import com.commonsware.knosh.common.RuntimeContext
import de.infix.testBalloon.framework.core.testSuite
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import okio.fakefilesystem.FakeFileSystem

private class TestPromptedCommand(private val sessions: McpSessionSet, private val onClose: () -> Unit) :
  PromptedCommand(interactive = false) {
  override suspend fun openMcpSessions(agentId: String, scope: CoroutineScope): McpSessionSet = sessions

  override suspend fun closeMcpSessions(sessions: McpSessionSet) {
    onClose()
  }

  suspend fun <T> exposedWithMcpSessions(agentId: String, scope: CoroutineScope, block: suspend () -> T): T =
    withMcpSessions(agentId, scope, block)
}

/** An empty [McpSessionSet], obtained via the real production path against an unconfigured (no `mcp:`) factory. */
private suspend fun emptyMcpSessionSet(scope: CoroutineScope): McpSessionSet =
  AIAgentFactory(scope, context = RuntimeContext(fileSystem = FakeFileSystem())).openMcpSessions()

val PromptedCommandTest by testSuite {
  test("withMcpSessions closes the session set after block succeeds") {
    val scope = CoroutineScope(SupervisorJob())
    var closed = false
    val command = TestPromptedCommand(emptyMcpSessionSet(scope), onClose = { closed = true })

    val result = command.exposedWithMcpSessions("test-agent", scope) { "ok" }

    result shouldBe "ok"
    closed shouldBe true

    scope.cancel()
  }

  test("withMcpSessions closes the session set when block throws") {
    val scope = CoroutineScope(SupervisorJob())
    var closed = false
    val command = TestPromptedCommand(emptyMcpSessionSet(scope), onClose = { closed = true })

    shouldThrow<IllegalStateException> {
      command.exposedWithMcpSessions("test-agent", scope) { throw IllegalStateException("boom") }
    }

    closed shouldBe true

    scope.cancel()
  }
}
