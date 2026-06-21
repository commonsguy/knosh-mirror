package com.commonsware.knosh.agents

import dev.drewhamilton.poko.Poko
import java.util.Locale

private const val MILLIS_PER_SECOND = 1000.0

/**
 * Metrics collected from a single agent run.
 *
 * Token counts come from [ai.koog.prompt.message.ResponseMetaInfo] accumulated across every LLM call in the run. Counts
 * are `null` when the provider did not report them (e.g. some Ollama models).
 *
 * @property inputTokens total input (prompt) tokens across all LLM calls, or `null` if unavailable
 * @property outputTokens total output (completion) tokens across all LLM calls, or `null` if unavailable
 * @property llmCallCount number of LLM calls made during the run
 * @property toolCallCount number of tool calls initiated during the run
 * @property elapsedMs wall-clock milliseconds from agent start to agent completion
 */
@Poko
public class AgentRunMetrics(
  public val inputTokens: Int?,
  public val outputTokens: Int?,
  public val llmCallCount: Int,
  public val toolCallCount: Int,
  public val elapsedMs: Long,
) {
  /**
   * Formats the metrics as a single human-readable summary line.
   *
   * When token counts are available the line includes them; when unavailable the token segment is omitted. Example with
   * tokens: `42,318 in / 1,205 out tokens · 6 LLM calls · 3 tool calls · 12.4 seconds` Example without tokens: `6 LLM
   * calls · 3 tool calls · 12.4 seconds`
   *
   * @return the formatted summary line
   */
  public fun format(): String {
    val seconds = elapsedMs / MILLIS_PER_SECOND
    val timeStr = String.format(Locale.US, "%.1f seconds", seconds)
    val llmStr = "$llmCallCount LLM ${if (llmCallCount == 1) "call" else "calls"}"
    val toolStr = "$toolCallCount tool ${if (toolCallCount == 1) "call" else "calls"}"

    return if (inputTokens != null || outputTokens != null) {
      val inStr = inputTokens?.let { String.format(Locale.US, "%,d", it) } ?: "?"
      val outStr = outputTokens?.let { String.format(Locale.US, "%,d", it) } ?: "?"
      "$inStr in / $outStr out tokens · $llmStr · $toolStr · $timeStr"
    } else {
      "$llmStr · $toolStr · $timeStr"
    }
  }

  public companion object {
    /**
     * Combines the metrics of several agent runs into one summary.
     *
     * Token counts are summed across [runs], treating a `null` count as unavailable: the aggregate count is `null` only
     * when no run reported it, otherwise it is the sum of the runs that did. Call counts are summed. [elapsedMs] is the
     * caller-supplied wall-clock duration of the whole batch — not a sum of per-run durations — because runs may
     * overlap when executed in parallel.
     *
     * @param runs the per-run metrics to combine; may be empty
     * @param elapsedMs the wall-clock duration of the whole batch, in milliseconds
     * @return the combined [AgentRunMetrics]
     */
    public fun aggregate(runs: List<AgentRunMetrics>, elapsedMs: Long): AgentRunMetrics {
      val inputs = runs.mapNotNull { it.inputTokens }
      val outputs = runs.mapNotNull { it.outputTokens }

      return AgentRunMetrics(
        inputTokens = if (inputs.isEmpty()) null else inputs.sum(),
        outputTokens = if (outputs.isEmpty()) null else outputs.sum(),
        llmCallCount = runs.sumOf { it.llmCallCount },
        toolCallCount = runs.sumOf { it.toolCallCount },
        elapsedMs = elapsedMs,
      )
    }
  }
}
