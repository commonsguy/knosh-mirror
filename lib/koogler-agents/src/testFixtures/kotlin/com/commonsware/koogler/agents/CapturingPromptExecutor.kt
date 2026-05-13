package com.commonsware.koogler.agents

import ai.koog.agents.core.tools.ToolDescriptor
import ai.koog.prompt.dsl.ModerationResult
import ai.koog.prompt.dsl.Prompt
import ai.koog.prompt.executor.model.PromptExecutor
import ai.koog.prompt.llm.LLModel
import ai.koog.prompt.message.Message
import ai.koog.prompt.message.ResponseMetaInfo
import ai.koog.prompt.streaming.StreamFrame
import kotlin.time.Instant
import kotlinx.coroutines.flow.Flow

/**
 * A [PromptExecutor] that records every [Prompt] and tool descriptor list it receives, and returns a hard-coded
 * assistant reply.
 *
 * Intended for use in tests. [executeStreaming] and [moderate] throw [UnsupportedOperationException] because a simple
 * single-turn agent loop never calls them.
 *
 * @param response the assistant reply returned from [execute]; defaults to `"mock response"`
 */
public class CapturingPromptExecutor(
  private val response: String = "mock response",
) : PromptExecutor() {
  /** Every [Prompt] passed to [execute], in call order. */
  public val capturedPrompts: MutableList<Prompt> = mutableListOf()

  /** Every tool descriptor list passed to [execute], in call order. */
  public val capturedTools: MutableList<List<ToolDescriptor>> = mutableListOf()

  override suspend fun execute(prompt: Prompt, model: LLModel, tools: List<ToolDescriptor>): List<Message.Response> {
    capturedPrompts += prompt
    capturedTools += tools

    return listOf(Message.Assistant(response, ResponseMetaInfo(Instant.DISTANT_PAST)))
  }

  override fun executeStreaming(prompt: Prompt, model: LLModel, tools: List<ToolDescriptor>): Flow<StreamFrame> =
    throw UnsupportedOperationException()

  override suspend fun moderate(prompt: Prompt, model: LLModel): ModerationResult =
    throw UnsupportedOperationException()

  @Suppress("EmptyFunctionBlock") override fun close() {}
}
