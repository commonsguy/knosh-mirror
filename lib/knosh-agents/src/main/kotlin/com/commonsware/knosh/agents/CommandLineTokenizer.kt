package com.commonsware.knosh.agents

private const val DOUBLE_QUOTE = '"'
private const val SINGLE_QUOTE = '\''
private const val BACKSLASH = '\\'

/** Mutable accumulation state threaded through [tokenizeCommandLine]'s per-character helpers. */
private class TokenizerState {
  val tokens: MutableList<String> = mutableListOf()
  val current: StringBuilder = StringBuilder()
  var hasCurrent: Boolean = false
  var quote: Char? = null
}

/**
 * Splits a shell-like command line string into argv tokens.
 *
 * This is a lightweight, POSIX-inspired tokenizer, not a full shell parser: it supports unquoted whitespace splitting,
 * single- and double-quoted grouping, and backslash escaping (literal inside single quotes, escaping inside double
 * quotes and unquoted regions) — nothing else. There is no variable expansion, globbing, or support for shell
 * operators.
 *
 * @param input the command line to tokenize
 * @return the resulting argv tokens, in order; empty if [input] contains no non-whitespace content
 * @throws IllegalArgumentException if [input] contains an unterminated single or double quote
 */
internal fun tokenizeCommandLine(input: String): List<String> {
  val state = TokenizerState()
  var i = 0

  while (i < input.length) {
    i =
      when (state.quote) {
        SINGLE_QUOTE -> consumeSingleQuoted(input, i, state)
        DOUBLE_QUOTE -> consumeDoubleQuoted(input, i, state)
        else -> consumeUnquoted(input, i, state)
      }
  }

  require(state.quote == null) { "Unterminated ${state.quote} quote in command line: $input" }

  if (state.hasCurrent) state.tokens += state.current.toString()

  return state.tokens
}

private fun consumeSingleQuoted(input: String, index: Int, state: TokenizerState): Int {
  val c = input[index]

  if (c == SINGLE_QUOTE) {
    state.quote = null
  } else {
    state.current.append(c)
  }

  return index + 1
}

private fun consumeDoubleQuoted(input: String, index: Int, state: TokenizerState): Int {
  val c = input[index]

  return when {
    c == DOUBLE_QUOTE -> {
      state.quote = null
      index + 1
    }

    c == BACKSLASH && index + 1 < input.length -> {
      state.current.append(input[index + 1])
      index + 2
    }

    else -> {
      state.current.append(c)
      index + 1
    }
  }
}

private fun consumeUnquoted(input: String, index: Int, state: TokenizerState): Int {
  val c = input[index]

  return when {
    c == SINGLE_QUOTE || c == DOUBLE_QUOTE -> {
      state.quote = c
      state.hasCurrent = true
      index + 1
    }

    c == BACKSLASH && index + 1 < input.length -> {
      state.current.append(input[index + 1])
      state.hasCurrent = true
      index + 2
    }

    c.isWhitespace() -> {
      if (state.hasCurrent) {
        state.tokens += state.current.toString()
        state.current.clear()
        state.hasCurrent = false
      }

      index + 1
    }

    else -> {
      state.current.append(c)
      state.hasCurrent = true
      index + 1
    }
  }
}
