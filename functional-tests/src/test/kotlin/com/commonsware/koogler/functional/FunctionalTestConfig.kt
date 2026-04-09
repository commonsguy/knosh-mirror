package com.commonsware.koogler.functional

import java.net.URI

internal const val OLLAMA_URL = "http://localhost:11434"
internal const val OLLAMA_MODEL_PROVIDER = "ollama"
internal const val OLLAMA_MODEL_NAME = "qwen3.5"
internal const val OLLAMA_TEMPERATURE = 1.0
internal const val FUNCTIONAL_AGENT_ID = "functional-test-agent"

/**
 * Throws [AssertionError] immediately if Ollama is not reachable at [OLLAMA_URL].
 *
 * Call at the top of each functional test so failures are attributed to connectivity, not to the agent logic under
 * test.
 */
internal fun requireOllamaReachable() {
  try {
    val conn = URI(OLLAMA_URL).toURL().openConnection()

    conn.connectTimeout = 3_000
    conn.connect()
    conn.getInputStream().close()
  } catch (e: Exception) {
    throw AssertionError(
      "Ollama is not reachable at $OLLAMA_URL — start Ollama and pull $OLLAMA_MODEL_NAME before running " +
        "functional tests",
      e,
    )
  }
}

/**
 * Returns the full content of an agent Markdown config file using the shared functional-test constants.
 *
 * @param systemPrompt the system prompt to embed after the YAML frontmatter
 * @return a string in the agent Markdown format expected by [com.commonsware.koogler.agents.AIAgentFactory]
 */
internal fun agentMarkdown(systemPrompt: String): String =
  """
  ---
  model: $OLLAMA_MODEL_PROVIDER/$OLLAMA_MODEL_NAME
  temperature: $OLLAMA_TEMPERATURE
  ---
  $systemPrompt
  """
    .trimIndent()
