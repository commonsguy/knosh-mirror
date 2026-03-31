import org.jetbrains.kotlin.gradle.dsl.ExplicitApiMode

plugins {
  `java-test-fixtures`
  id("buildsrc.convention.kotlin-jvm-library")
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
