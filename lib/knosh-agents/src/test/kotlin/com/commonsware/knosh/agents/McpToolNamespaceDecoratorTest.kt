package com.commonsware.knosh.agents

import ai.koog.agents.core.tools.Tool
import ai.koog.agents.core.tools.annotations.LLMDescription
import ai.koog.serialization.JSONElement
import ai.koog.serialization.JSONSerializer
import ai.koog.serialization.kotlinx.KotlinxSerializer
import ai.koog.serialization.typeToken
import de.infix.testBalloon.framework.core.testSuite
import io.kotest.matchers.shouldBe
import kotlinx.serialization.Serializable

@Serializable private data class NamespaceStubArgs(@property:LLMDescription("unused") val value: String)

private class NamespaceStubTool(name: String) :
  Tool<NamespaceStubArgs, String>(
    argsType = typeToken<NamespaceStubArgs>(),
    resultType = typeToken<String>(),
    name = name,
    description = "stub",
  ) {
  var executedWithName: String? = null

  override suspend fun execute(args: NamespaceStubArgs): String {
    executedWithName = name
    return "executed:${args.value}"
  }

  override fun decodeResult(rawResult: JSONElement, serializer: JSONSerializer): String = "decoded:$rawResult"

  override fun encodeResult(result: String, serializer: JSONSerializer): JSONElement =
    serializer.encodeToJSONElement("encoded:$result", resultType)

  override fun encodeResultToString(result: String, serializer: JSONSerializer): String = "stringified:$result"
}

val McpToolNamespaceDecoratorTest by testSuite {
  test("the advertised descriptor name is prefixed by the server handle") {
    val decorator = McpToolNamespaceDecorator(NamespaceStubTool(name = "cat"), serverHandle = "ksrc-mcp")

    decorator.name shouldBe "ksrc-mcp_cat"
  }

  test("the wrapped tool still sees its original name at execution") {
    val stub = NamespaceStubTool(name = "cat")
    val decorator = McpToolNamespaceDecorator(stub, serverHandle = "ksrc-mcp")

    val result = decorator.execute(NamespaceStubArgs("arg"))

    result shouldBe "executed:arg"
    stub.executedWithName shouldBe "cat"
  }

  test("decodeResult is forwarded to the wrapped tool") {
    val decorator = McpToolNamespaceDecorator(NamespaceStubTool(name = "cat"), serverHandle = "ksrc-mcp")
    val serializer = KotlinxSerializer()
    val rawResult = serializer.encodeToJSONElement("raw", typeToken<String>())

    decorator.decodeResult(rawResult, serializer) shouldBe "decoded:$rawResult"
  }

  test("encodeResult is forwarded to the wrapped tool") {
    val decorator = McpToolNamespaceDecorator(NamespaceStubTool(name = "cat"), serverHandle = "ksrc-mcp")
    val serializer = KotlinxSerializer()

    val encoded = decorator.encodeResult("value", serializer)

    encoded shouldBe serializer.encodeToJSONElement("encoded:value", typeToken<String>())
  }

  test("encodeResultToString is forwarded to the wrapped tool") {
    val decorator = McpToolNamespaceDecorator(NamespaceStubTool(name = "cat"), serverHandle = "ksrc-mcp")
    val serializer = KotlinxSerializer()

    decorator.encodeResultToString("value", serializer) shouldBe "stringified:value"
  }
}
