import org.jetbrains.kotlin.gradle.dsl.ExplicitApiMode

plugins {
  id("buildsrc.convention.kotlin-jvm-library")
  alias(libs.plugins.kotlinPluginSerialization)
  alias(libs.plugins.testBalloon)
}

dependencies {
  api(libs.koog.agents)
  api(libs.kotlinxSerializationCore)
  testImplementation(libs.testBalloon.core)
  testImplementation(libs.testBalloon.kotest)
}

kotlin { explicitApi = ExplicitApiMode.Strict }
