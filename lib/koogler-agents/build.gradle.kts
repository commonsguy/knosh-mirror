import org.jetbrains.kotlin.gradle.dsl.ExplicitApiMode

plugins {
  id("buildsrc.convention.kotlin-jvm-library")
  `java-test-fixtures` // must come after the convention plugin
  alias(libs.plugins.kotlinPluginSerialization)
  alias(libs.plugins.testBalloon)
}

dependencies {
  api(libs.kmpLogger)
  api(libs.koog.agents)
  api(project(":lib:koogler-tools"))
  implementation(libs.koog.http.client.ktor)
  implementation(libs.koog.mistral)
  implementation(libs.kotlinxSerializationJson)
  implementation(libs.ktor.client.core)
  implementation(libs.ktor.client.cio)
  implementation(libs.yamlkt)
  testImplementation(libs.ktor.client.mock)
  testImplementation(libs.testBalloon.core)
  testImplementation(libs.testBalloon.kotest)
}

kotlin { explicitApi = ExplicitApiMode.Strict }

kover { currentProject { sources { excludedSourceSets.add("testFixtures") } } }

koverGate {
  minBranchCoverage.set(85)
  minClassCoverage.set(100)
  minInstructionCoverage.set(96)
  minLineCoverage.set(98)
  minMethodCoverage.set(100)
}

tasks.named("check") { finalizedBy(tasks.named("koverGateReport")) }
