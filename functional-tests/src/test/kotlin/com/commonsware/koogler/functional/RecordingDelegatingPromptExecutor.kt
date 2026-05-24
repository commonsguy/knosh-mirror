package com.commonsware.koogler.functional

import ai.koog.agents.core.tools.ToolDescriptor
import ai.koog.prompt.Prompt
import ai.koog.prompt.dsl.ModerationResult
import ai.koog.prompt.executor.model.PromptExecutor
import ai.koog.prompt.llm.LLModel
import ai.koog.prompt.message.Message
import ai.koog.prompt.streaming.StreamFrame
import kotlinx.coroutines.flow.Flow

/**
 * A [PromptExecutor] that forwards all calls to [delegate].
 *
 * In Koog 1.0.0, tool calls are handled internally by the executor and not exposed in the response. The
 * [recordedToolCallNames] list is maintained for API compatibility but will be empty, as tool call information is not
 * available after the fact from the final assistant message.
 *
 * @property delegate the real executor to forward all calls to
 */
internal class RecordingDelegatingPromptExecutor(private val delegate: PromptExecutor) : PromptExecutor() {

  /**
   * Names of tools requested by the model, in the order they were requested across all turns. Note: This list will be
   * empty in Koog 1.0.0 as tool call information is internal to the executor.
   */
  val recordedToolCallNames: MutableList<String> = mutableListOf()

  override suspend fun execute(prompt: Prompt, model: LLModel, tools: List<ToolDescriptor>): Message.Assistant =
    delegate.execute(prompt, model, tools)

  override fun executeStreaming(prompt: Prompt, model: LLModel, tools: List<ToolDescriptor>): Flow<StreamFrame> =
    delegate.executeStreaming(prompt, model, tools)

  override suspend fun moderate(prompt: Prompt, model: LLModel): ModerationResult = delegate.moderate(prompt, model)

  override fun close() {
    delegate.close()
  }
}
