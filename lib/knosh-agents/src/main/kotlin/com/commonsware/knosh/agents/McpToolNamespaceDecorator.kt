package com.commonsware.knosh.agents

import ai.koog.agents.core.tools.Tool
import ai.koog.serialization.JSONElement
import ai.koog.serialization.JSONSerializer

/**
 * A [Tool] decorator that advertises [wrapped] under `"<serverHandle>_<wrapped.name>"` while delegating every behavior
 * to [wrapped], whose own descriptor (and therefore the unprefixed wire name an MCP client sends) is untouched.
 *
 * @param A the tool's argument type
 * @param B the tool's result type
 * @param wrapped the tool being namespaced
 * @param serverHandle the MCP server handle prefixing [wrapped]'s advertised name
 */
internal class McpToolNamespaceDecorator<A, B>(private val wrapped: Tool<A, B>, private val serverHandle: String) :
  Tool<A, B>(
    argsType = wrapped.argsType,
    resultType = wrapped.resultType,
    descriptor = wrapped.descriptor.copy(name = "${serverHandle}_${wrapped.descriptor.name}"),
  ) {
  /** [wrapped]'s own unprefixed name — the raw name the MCP server itself calls this tool. */
  internal val rawName: String
    get() = wrapped.descriptor.name

  /**
   * Delegates execution to [wrapped].
   *
   * @param args the tool arguments supplied by the LLM
   * @return the result from [wrapped]
   */
  override suspend fun execute(args: A): B = wrapped.execute(args)

  /**
   * Delegates result decoding to [wrapped].
   *
   * @param rawResult the raw JSON element to decode
   * @param serializer the JSON serializer to use
   * @return the decoded result
   */
  override fun decodeResult(rawResult: JSONElement, serializer: JSONSerializer): B =
    wrapped.decodeResult(rawResult, serializer)

  /**
   * Delegates result encoding to [wrapped].
   *
   * @param result the result to encode
   * @param serializer the JSON serializer to use
   * @return the encoded JSON element
   */
  override fun encodeResult(result: B, serializer: JSONSerializer): JSONElement =
    wrapped.encodeResult(result, serializer)

  /**
   * Delegates result-to-string encoding to [wrapped].
   *
   * @param result the result to encode
   * @param serializer the JSON serializer to use
   * @return the string representation shown to the LLM
   */
  override fun encodeResultToString(result: B, serializer: JSONSerializer): String =
    wrapped.encodeResultToString(result, serializer)
}
