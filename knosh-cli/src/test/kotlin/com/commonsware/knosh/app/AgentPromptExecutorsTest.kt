package com.commonsware.knosh.app

import ai.koog.agents.core.tools.ToolRegistry
import com.commonsware.knosh.agents.AIAgentFactory
import com.commonsware.knosh.agents.AgentRunConfig
import com.commonsware.knosh.api.KnoshApi
import com.commonsware.knosh.api.PromptRunConfig
import com.commonsware.knosh.common.RuntimeContext
import de.infix.testBalloon.framework.core.testSuite
import io.kotest.matchers.string.shouldContain
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import okio.fakefilesystem.FakeFileSystem

val AgentPromptExecutorsTest by testSuite {
  test("agentPromptExecutor() invokes runPrompt and returns the error message for an unresolvable agent") {
    val scope = CoroutineScope(SupervisorJob())
    val executor = agentPromptExecutor { s ->
      KnoshApi(s, factory = AIAgentFactory(s, context = RuntimeContext(fileSystem = FakeFileSystem())))
    }

    val result =
      executor(
        "hello",
        "nonexistent-knosh-xyz-test-agent",
        scope,
        AgentRunConfig(),
        PromptRunConfig(),
        ToolRegistry.EMPTY,
        null,
        null,
      )

    result shouldContain "not found"

    scope.cancel()
  }
}
