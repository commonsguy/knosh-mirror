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
 * A [PromptExecutor] that forwards all calls to [delegate] and records the names of tools requested by the model, the
 * names of tools offered to the model, and the content of tool results observed across all turns.
 *
 * Tool calls are recorded by inspecting [MessagePart.Tool.Call] entries in [Message.Assistant.parts] after each
 * [execute] call. Offered tool names are recorded from the `tools` argument of each [execute] call. Tool-result content
 * is recorded by inspecting [MessagePart.Tool.Result] entries in the newly-appended [Prompt.messages] on each [execute]
 * call, since a result a turn observed is a request part sent back to the model on the *next* call, not part of any
 * [Message.Assistant] this class sees returned.
 *
 * @property delegate the real executor to forward all calls to
 */
internal class RecordingDelegatingPromptExecutor(private val delegate: PromptExecutor) : PromptExecutor() {

  /** Names of tools requested by the model, in the order they were requested across all turns. */
  val recordedToolCallNames: MutableList<String> = mutableListOf()

  /** Names of tools offered to the model, accumulated across all turns. */
  val recordedOfferedToolNames: MutableSet<String> = mutableSetOf()

  /** Text content of tool results observed in the prompt across all turns, in the order they were observed. */
  val recordedToolResultContents: MutableList<String> = mutableListOf()

  private var seenMessageCount = 0

  override suspend fun execute(prompt: Prompt, model: LLModel, tools: List<ToolDescriptor>): Message.Assistant {
    recordedOfferedToolNames.addAll(tools.map { it.name })

    prompt.messages.drop(seenMessageCount).forEach { message ->
      message.parts.filterIsInstance<MessagePart.Tool.Result>().forEach { toolResult ->
        recordedToolResultContents.add(
          toolResult.parts.filterIsInstance<MessagePart.Text>().joinToString("\n") { it.text }
        )
      }
    }
    seenMessageCount = prompt.messages.size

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
