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
  implementation(libs.kotlinxSerializationJson)
  implementation(libs.ktor.client.core)
  implementation(libs.ktor.client.cio)
  implementation(libs.yamlkt)
  testImplementation(libs.testBalloon.core)
  testImplementation(libs.testBalloon.kotest)
}

kotlin { explicitApi = ExplicitApiMode.Strict }

koverGate {
  minBranchCoverage.set(77)
  minClassCoverage.set(100)
  minInstructionCoverage.set(90)
  minLineCoverage.set(95)
  minMethodCoverage.set(94)
}
