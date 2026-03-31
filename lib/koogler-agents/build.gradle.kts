import org.jetbrains.kotlin.gradle.dsl.ExplicitApiMode

plugins {
  id("buildsrc.convention.kotlin-jvm-library")
  `java-test-fixtures` // must come after the convention plugin
  alias(libs.plugins.kotlinPluginSerialization)
  alias(libs.plugins.testBalloon)
}

dependencies {
  api(project(":lib:koogler-tools"))
  api(libs.koog.agents)
  implementation(libs.kotlinxSerializationJson)
  implementation(libs.ktor.client.core)
  implementation(libs.ktor.client.cio)
  implementation(libs.yamlkt)
  testImplementation(libs.testBalloon.core)
  testImplementation(libs.testBalloon.kotest)
}

kotlin { explicitApi = ExplicitApiMode.Strict }
