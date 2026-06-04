package com.commonsware.knosh.functional

import ai.koog.agents.core.tools.ToolDescriptor
import ai.koog.prompt.Prompt
import ai.koog.prompt.dsl.ModerationResult
import ai.koog.prompt.executor.model.PromptExecutor
import ai.koog.prompt.llm.LLModel
import ai.koog.prompt.message.Message
import ai.koog.prompt.message.MessagePart
import ai.koog.prompt.streaming.StreamFrame
import kotlinx.coroutines.flow.Flow

/**
 * A [PromptExecutor] that forwards all calls to [delegate] and records the names of tools requested by the model across
 * all turns.
 *
 * Tool calls are recorded by inspecting [MessagePart.Tool.Call] entries in [Message.Assistant.parts] after each
 * [execute] call.
 *
 * @property delegate the real executor to forward all calls to
 */
internal class RecordingDelegatingPromptExecutor(private val delegate: PromptExecutor) : PromptExecutor() {

  /** Names of tools requested by the model, in the order they were requested across all turns. */
  val recordedToolCallNames: MutableList<String> = mutableListOf()

  override suspend fun execute(prompt: Prompt, model: LLModel, tools: List<ToolDescriptor>): Message.Assistant {
    val result = delegate.execute(prompt, model, tools)

    result.parts.filterIsInstance<MessagePart.Tool.Call>().forEach { toolCall ->
      recordedToolCallNames.add(toolCall.tool)
    }

    return result
  }

  override fun executeStreaming(prompt: Prompt, model: LLModel, tools: List<ToolDescriptor>): Flow<StreamFrame> =
    delegate.executeStreaming(prompt, model, tools)

  override suspend fun moderate(prompt: Prompt, model: LLModel): ModerationResult = delegate.moderate(prompt, model)

  override fun close() {
    delegate.close()
  }
}
