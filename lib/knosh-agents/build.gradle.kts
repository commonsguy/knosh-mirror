import org.jetbrains.kotlin.gradle.dsl.ExplicitApiMode

plugins {
  id("buildsrc.convention.kotlin-jvm-library")
  `java-test-fixtures` // must come after the convention plugin
  alias(libs.plugins.kotlinPluginSerialization)
  alias(libs.plugins.testBalloon)
}

dependencies {
  api(project(":lib:knosh-common"))
  api(project(":lib:knosh-tools"))
  api(libs.kmpLogger)
  api(libs.koog.agents.core) {
    exclude(group = "ai.koog", module = "agents-utils")
    exclude(group = "ai.koog", module = "prompt-markdown")
    exclude(group = "io.ktor", module = "ktor-server-cio")
    exclude(group = "io.ktor", module = "ktor-server-sse")
  }
  api(libs.okio)

  implementation(libs.koog.agents.mcp) { exclude(group = "ai.koog", module = "prompt-executor-llms-all") }
  implementation(libs.koog.anthropic)
  implementation(libs.koog.http.client.ktor)
  implementation(libs.koog.mistral)
  implementation(libs.koog.ollama)
  implementation(libs.kotlinxSerializationJson)
  implementation(libs.kotlinxIoCore)
  implementation(libs.ktor.client.cio)
  implementation(libs.ktor.client.core)
  implementation(libs.yamlkt)

  testImplementation(libs.kotlinxDatetime)
  testImplementation(libs.ktor.client.mock)
  testImplementation(libs.ktor.server.cio)
  testImplementation(libs.mcp.kotlin.sdk.server)
  testImplementation(libs.okio.fakefilesystem)
  testImplementation(libs.testBalloon.core)
  testImplementation(libs.testBalloon.kotest)
}

kotlin { explicitApi = ExplicitApiMode.Strict }

kover { currentProject { sources { excludedSourceSets.add("testFixtures") } } }

koverGate {
  minBranchCoverage.set(90)
  minClassCoverage.set(100)
  minInstructionCoverage.set(97)
  minLineCoverage.set(97)
  minMethodCoverage.set(100)
}

tasks.named("check") { finalizedBy(tasks.named("koverGateReport")) }
