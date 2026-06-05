package com.commonsware.knosh.functional

import okio.fakefilesystem.FakeFileSystem

internal const val FUNCTIONAL_AGENT_ID = "functional-test-agent"

/**
 * Model identifier used in mock-LLM functional tests. Not interpreted by the executor — `MockPromptExecutor` ignores
 * the model parameter — but [com.commonsware.knosh.agents.AIAgentFactory] still parses it from the agent's frontmatter,
 * so the value must be syntactically valid.
 */
private const val MOCK_MODEL = "ollama/mock-model"
private const val MOCK_TEMPERATURE = 0.0

/** Creates a fresh in-memory [FakeFileSystem] for one test. */
internal fun newFakeFileSystem(): FakeFileSystem = FakeFileSystem()

/** Returns the full content of an agent Markdown config file for functional tests. */
internal fun agentMarkdown(systemPrompt: String): String =
  """
  ---
  model: "$MOCK_MODEL"
  temperature: $MOCK_TEMPERATURE
  permission:
    external_directory:
      "/work/**": allow
      "/work": allow
  ---
  $systemPrompt
  """
    .trimIndent()
