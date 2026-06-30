import org.jetbrains.kotlin.gradle.dsl.ExplicitApiMode

plugins {
  id("buildsrc.convention.kotlin-jvm-library")
  alias(libs.plugins.kotlinPluginSerialization)
  alias(libs.plugins.testBalloon)
}

dependencies {
  api(project(":lib:knosh-common"))
  api(libs.okio)

  implementation(libs.kotlinxSerializationJson)
  implementation(libs.yamlkt)

  testImplementation(libs.okio.fakefilesystem)
  testImplementation(libs.testBalloon.core)
  testImplementation(libs.testBalloon.kotest)
}

kotlin { explicitApi = ExplicitApiMode.Strict }

// Generated @Serializable code is excluded project-wide by the kotlin-jvm convention plugin.

koverGate {
  minBranchCoverage.set(97)
  minClassCoverage.set(100)
  minInstructionCoverage.set(99)
  minLineCoverage.set(100)
  minMethodCoverage.set(100)
}

tasks.named("check") { finalizedBy(tasks.named("koverGateReport")) }
