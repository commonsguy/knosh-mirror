package com.commonsware.knosh.agents

import de.infix.testBalloon.framework.core.testSuite
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.maps.shouldContainKey
import io.kotest.matchers.maps.shouldNotContainKey
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

private fun jsonObjectOf(vararg pairs: Pair<String, JsonElement>) = JsonObject(mapOf(*pairs))

val ConfigMergeTest by testSuite {
  test("disjoint mcp handles produce the union of both") {
    val global = jsonObjectOf("mcp" to jsonObjectOf("bar" to jsonObjectOf("commandLine" to JsonPrimitive("bar-cmd"))))
    val local = jsonObjectOf("mcp" to jsonObjectOf("foo" to jsonObjectOf("commandLine" to JsonPrimitive("foo-cmd"))))

    val merged = mergeConfigEntries(global, local)

    val mcp = merged.getValue("mcp").jsonObject
    mcp shouldContainKey "bar"
    mcp shouldContainKey "foo"
  }

  test("full local definition for a shared handle takes the local definition") {
    val global =
      jsonObjectOf("mcp" to jsonObjectOf("bar" to jsonObjectOf("commandLine" to JsonPrimitive("global-cmd"))))
    val local = jsonObjectOf("mcp" to jsonObjectOf("bar" to jsonObjectOf("commandLine" to JsonPrimitive("local-cmd"))))

    val merged = mergeConfigEntries(global, local)

    val bar = merged.getValue("mcp").jsonObject.getValue("bar").jsonObject
    bar.getValue("commandLine").jsonPrimitive.content shouldBe "local-cmd"
  }

  test("enabled-only local entry overlays the global definition") {
    val global =
      jsonObjectOf(
        "mcp" to
          jsonObjectOf(
            "bar" to jsonObjectOf("commandLine" to JsonPrimitive("bar-cmd"), "enabled" to JsonPrimitive(true))
          )
      )
    val local = jsonObjectOf("mcp" to jsonObjectOf("bar" to jsonObjectOf("enabled" to JsonPrimitive(false))))

    val merged = mergeConfigEntries(global, local)

    val bar = merged.getValue("mcp").jsonObject.getValue("bar").jsonObject
    bar.getValue("commandLine").jsonPrimitive.content shouldBe "bar-cmd"
    bar.getValue("enabled").jsonPrimitive.boolean shouldBe false
  }

  test("enabled-only local entry can re-enable a globally-disabled server") {
    val global =
      jsonObjectOf(
        "mcp" to
          jsonObjectOf(
            "bar" to jsonObjectOf("commandLine" to JsonPrimitive("bar-cmd"), "enabled" to JsonPrimitive(false))
          )
      )
    val local = jsonObjectOf("mcp" to jsonObjectOf("bar" to jsonObjectOf("enabled" to JsonPrimitive(true))))

    val merged = mergeConfigEntries(global, local)

    val bar = merged.getValue("mcp").jsonObject.getValue("bar").jsonObject
    bar.getValue("commandLine").jsonPrimitive.content shouldBe "bar-cmd"
    bar.getValue("enabled").jsonPrimitive.boolean shouldBe true
  }

  test("local entry naming enabled plus another field replaces the global entry wholesale") {
    val global =
      jsonObjectOf(
        "mcp" to
          jsonObjectOf(
            "bar" to jsonObjectOf("commandLine" to JsonPrimitive("bar-cmd"), "enabled" to JsonPrimitive(true))
          )
      )
    val local =
      jsonObjectOf(
        "mcp" to jsonObjectOf("bar" to jsonObjectOf("enabled" to JsonPrimitive(false), "timeout" to JsonPrimitive(5)))
      )

    val merged = mergeConfigEntries(global, local)

    val bar = merged.getValue("mcp").jsonObject.getValue("bar").jsonObject
    bar shouldNotContainKey "commandLine"
    bar.getValue("timeout").jsonPrimitive.content shouldBe "5"
  }

  test("toolLimits present in both files merges field-wise") {
    val global = jsonObjectOf("toolLimits" to jsonObjectOf("grepMaxMatches" to JsonPrimitive(50)))
    val local = jsonObjectOf("toolLimits" to jsonObjectOf("globMaxFiles" to JsonPrimitive(10)))

    val merged = mergeConfigEntries(global, local)

    val toolLimits = merged.getValue("toolLimits").jsonObject
    toolLimits.getValue("grepMaxMatches").jsonPrimitive.content shouldBe "50"
    toolLimits.getValue("globMaxFiles").jsonPrimitive.content shouldBe "10"
  }

  test("webFetch present in both files merges field-wise and allowedHosts is taken whole from local") {
    val global =
      jsonObjectOf("webFetch" to jsonObjectOf("allowedHosts" to JsonArray(listOf(JsonPrimitive("global.example.com")))))
    val local =
      jsonObjectOf(
        "webFetch" to
          jsonObjectOf(
            "allowedHosts" to JsonArray(listOf(JsonPrimitive("local.example.com"))),
            "allowInternalHosts" to JsonPrimitive(true),
          )
      )

    val merged = mergeConfigEntries(global, local)

    val webFetch = merged.getValue("webFetch").jsonObject
    webFetch.getValue("allowedHosts").toString() shouldContain "local.example.com"
    webFetch.getValue("allowInternalHosts").jsonPrimitive.boolean shouldBe true
  }

  test("a key outside the merged set still replaces") {
    val global = jsonObjectOf("ollamaURL" to JsonPrimitive("http://global"))
    val local = jsonObjectOf("ollamaURL" to JsonPrimitive("http://local"))

    val merged = mergeConfigEntries(global, local)

    merged.getValue("ollamaURL").jsonPrimitive.content shouldBe "http://local"
  }

  test("a non-object local value for a merged key replaces rather than merging") {
    val global = jsonObjectOf("mcp" to jsonObjectOf("bar" to jsonObjectOf("commandLine" to JsonPrimitive("bar-cmd"))))
    val local = jsonObjectOf("mcp" to JsonPrimitive(5))

    val merged = mergeConfigEntries(global, local)

    merged.getValue("mcp").jsonPrimitive.content shouldBe "5"
  }

  test("keys present in only one of the two maps pass through unchanged") {
    val global = jsonObjectOf("agentsDir" to JsonPrimitive("/global/agents"))
    val local = jsonObjectOf("commandsDir" to JsonPrimitive("/local/commands"))

    val merged = mergeConfigEntries(global, local)

    merged.getValue("agentsDir").jsonPrimitive.content shouldBe "/global/agents"
    merged.getValue("commandsDir").jsonPrimitive.content shouldBe "/local/commands"
  }

  test("enabled-only local entry with no global counterpart throws a dedicated exception") {
    val global = jsonObjectOf("mcp" to jsonObjectOf("bar" to jsonObjectOf("commandLine" to JsonPrimitive("bar-cmd"))))
    val local = jsonObjectOf("mcp" to jsonObjectOf("baz" to jsonObjectOf("enabled" to JsonPrimitive(false))))

    val message = shouldThrow<KnoshConfigException> { mergeConfigEntries(global, local) }.message.orEmpty()

    message shouldContain "baz"
    message shouldContain "enabled"
  }

  test("enabled-only global entry with no local counterpart throws the same dedicated exception") {
    val global = jsonObjectOf("mcp" to jsonObjectOf("baz" to jsonObjectOf("enabled" to JsonPrimitive(false))))
    val local = jsonObjectOf("mcp" to jsonObjectOf("bar" to jsonObjectOf("commandLine" to JsonPrimitive("bar-cmd"))))

    val message = shouldThrow<KnoshConfigException> { mergeConfigEntries(global, local) }.message.orEmpty()

    message shouldContain "baz"
    message shouldContain "enabled"
  }

  test("enabled-only entries in both files for the same handle throws the dedicated exception") {
    val global = jsonObjectOf("mcp" to jsonObjectOf("baz" to jsonObjectOf("enabled" to JsonPrimitive(false))))
    val local = jsonObjectOf("mcp" to jsonObjectOf("baz" to jsonObjectOf("enabled" to JsonPrimitive(true))))

    shouldThrow<KnoshConfigException> { mergeConfigEntries(global, local) }.message.orEmpty() shouldContain "baz"
  }

  test("negative control: an enabled-only overlay that successfully resolves does not throw") {
    val global =
      jsonObjectOf(
        "mcp" to
          jsonObjectOf(
            "bar" to jsonObjectOf("commandLine" to JsonPrimitive("bar-cmd"), "enabled" to JsonPrimitive(true))
          )
      )
    val local = jsonObjectOf("mcp" to jsonObjectOf("bar" to jsonObjectOf("enabled" to JsonPrimitive(false))))

    mergeConfigEntries(global, local)
  }
}
