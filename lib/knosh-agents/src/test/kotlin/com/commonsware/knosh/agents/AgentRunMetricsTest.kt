package com.commonsware.knosh.agents

import de.infix.testBalloon.framework.core.testSuite
import io.kotest.matchers.shouldBe

val AgentRunMetricsTest by testSuite {
  test("format() with all token counts") {
    val metrics =
      AgentRunMetrics(inputTokens = 42318, outputTokens = 1205, llmCallCount = 6, toolCallCount = 3, elapsedMs = 12400)

    metrics.format() shouldBe "42,318 in / 1,205 out tokens · 6 LLM calls · 3 tool calls · 12.4 seconds"
  }

  test("format() with null token counts omits token segment") {
    val metrics =
      AgentRunMetrics(inputTokens = null, outputTokens = null, llmCallCount = 4, toolCallCount = 1, elapsedMs = 5000)

    metrics.format() shouldBe "4 LLM calls · 1 tool call · 5.0 seconds"
  }

  test("format() with only input tokens uses question mark for output") {
    val metrics =
      AgentRunMetrics(inputTokens = 1000, outputTokens = null, llmCallCount = 2, toolCallCount = 0, elapsedMs = 3200)

    metrics.format() shouldBe "1,000 in / ? out tokens · 2 LLM calls · 0 tool calls · 3.2 seconds"
  }

  test("format() with only output tokens uses question mark for input") {
    val metrics =
      AgentRunMetrics(inputTokens = null, outputTokens = 500, llmCallCount = 1, toolCallCount = 2, elapsedMs = 1500)

    metrics.format() shouldBe "? in / 500 out tokens · 1 LLM call · 2 tool calls · 1.5 seconds"
  }

  test("format() uses singular 'call' for single LLM call") {
    val metrics =
      AgentRunMetrics(inputTokens = null, outputTokens = null, llmCallCount = 1, toolCallCount = 5, elapsedMs = 800)

    metrics.format() shouldBe "1 LLM call · 5 tool calls · 0.8 seconds"
  }

  test("format() uses singular 'call' for single tool call") {
    val metrics =
      AgentRunMetrics(inputTokens = null, outputTokens = null, llmCallCount = 3, toolCallCount = 1, elapsedMs = 2000)

    metrics.format() shouldBe "3 LLM calls · 1 tool call · 2.0 seconds"
  }

  test("format() formats large token counts with commas") {
    val metrics =
      AgentRunMetrics(
        inputTokens = 1000000,
        outputTokens = 999,
        llmCallCount = 10,
        toolCallCount = 20,
        elapsedMs = 60000,
      )

    metrics.format() shouldBe "1,000,000 in / 999 out tokens · 10 LLM calls · 20 tool calls · 60.0 seconds"
  }

  test("format() rounds elapsed to one decimal place") {
    val metrics =
      AgentRunMetrics(inputTokens = null, outputTokens = null, llmCallCount = 1, toolCallCount = 0, elapsedMs = 12345)

    metrics.format() shouldBe "1 LLM call · 0 tool calls · 12.3 seconds"
  }

  test("aggregate() sums token and call counts across runs") {
    val runs =
      listOf(
        AgentRunMetrics(inputTokens = 100, outputTokens = 10, llmCallCount = 2, toolCallCount = 1, elapsedMs = 1000),
        AgentRunMetrics(inputTokens = 200, outputTokens = 20, llmCallCount = 3, toolCallCount = 2, elapsedMs = 2000),
      )

    val aggregate = AgentRunMetrics.aggregate(runs, elapsedMs = 2500)

    aggregate.inputTokens shouldBe 300
    aggregate.outputTokens shouldBe 30
    aggregate.llmCallCount shouldBe 5
    aggregate.toolCallCount shouldBe 3
    aggregate.elapsedMs shouldBe 2500
  }

  test("aggregate() uses the supplied wall-clock, not the sum of run durations") {
    val runs =
      listOf(
        AgentRunMetrics(inputTokens = null, outputTokens = null, llmCallCount = 1, toolCallCount = 0, elapsedMs = 5000),
        AgentRunMetrics(inputTokens = null, outputTokens = null, llmCallCount = 1, toolCallCount = 0, elapsedMs = 7000),
      )

    val aggregate = AgentRunMetrics.aggregate(runs, elapsedMs = 7100)

    aggregate.elapsedMs shouldBe 7100
  }

  test("aggregate() reports null tokens only when no run reported them") {
    val runs =
      listOf(
        AgentRunMetrics(inputTokens = null, outputTokens = null, llmCallCount = 1, toolCallCount = 0, elapsedMs = 1000),
        AgentRunMetrics(inputTokens = 50, outputTokens = null, llmCallCount = 1, toolCallCount = 0, elapsedMs = 1000),
      )

    val aggregate = AgentRunMetrics.aggregate(runs, elapsedMs = 1500)

    aggregate.inputTokens shouldBe 50
    aggregate.outputTokens shouldBe null
  }

  test("aggregate() of an empty list yields zero counts and null tokens") {
    val aggregate = AgentRunMetrics.aggregate(emptyList(), elapsedMs = 800)

    aggregate.inputTokens shouldBe null
    aggregate.outputTokens shouldBe null
    aggregate.llmCallCount shouldBe 0
    aggregate.toolCallCount shouldBe 0
    aggregate.elapsedMs shouldBe 800
  }
}
