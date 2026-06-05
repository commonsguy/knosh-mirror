@file:Suppress("detekt:MatchingDeclarationName")

package com.commonsware.knosh.functional

import ai.koog.agents.testing.tools.MockExecutorDSLBuilder
import ai.koog.agents.testing.tools.getMockExecutor
import com.commonsware.knosh.agents.AIAgentFactory
import com.commonsware.knosh.api.KnoshApi
import com.commonsware.knosh.common.RuntimeContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import okio.Path.Companion.toPath
import okio.fakefilesystem.FakeFileSystem

/**
 * The result of a [runFunctionalTest] call.
 *
 * @property toolCalls the names of all tools requested by the model during the run, in order
 * @property response the final text response returned by the agent
 */
internal data class FunctionalTestResult(val toolCalls: List<String>, val response: String)

/**
 * Runs a functional test prompt against a [getMockExecutor]-built mock LLM and returns the recorded tool call names and
 * the agent's final text response.
 *
 * Real tools execute against [fakeFs] (injected via [RuntimeContext]). The agent's Markdown config is also written to
 * [fakeFs] under `~/.config/knosh/agents/`.
 *
 * @param prompt the prompt text to send to the agent
 * @param fakeFs the in-memory filesystem used both for the agent config and for fixtures the test set up
 * @param mockBlock configures the mock LLM via Koog's [getMockExecutor] DSL — typically one or more
 *   `mockLLMToolCall(...) onRequestContains "..."` lines plus `mockLLMAnswer(...).asDefaultResponse`
 * @return a [FunctionalTestResult] containing the tool call names and the agent's response
 */
internal suspend fun runFunctionalTest(
  prompt: String,
  fakeFs: FakeFileSystem,
  mockBlock: MockExecutorDSLBuilder.() -> Unit,
): FunctionalTestResult {
  val agentsDir = (System.getProperty("user.home").toPath()) / ".config" / "knosh" / "agents"

  fakeFs.createDirectories(agentsDir)
  fakeFs.write(agentsDir / "$FUNCTIONAL_AGENT_ID.md") {
    writeUtf8(agentMarkdown("You are a helpful assistant. Use available tools to answer questions accurately."))
  }

  val scope = CoroutineScope(SupervisorJob())
  val factory = AIAgentFactory(scope, context = RuntimeContext(fileSystem = fakeFs))
  val api = KnoshApi(scope, factory = factory)
  val mock = getMockExecutor { mockBlock() }
  val recordingExecutor = RecordingDelegatingPromptExecutor(mock)

  try {
    val response =
      api.runPrompt(prompt, FUNCTIONAL_AGENT_ID) { id ->
        factory.buildAgent(id, testPromptExecutor = recordingExecutor)
      }

    return FunctionalTestResult(recordingExecutor.recordedToolCallNames, response)
  } finally {
    factory.close()
    scope.cancel()
  }
}
