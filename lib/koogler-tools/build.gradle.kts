import org.jetbrains.kotlin.gradle.dsl.ExplicitApiMode

plugins {
  id("buildsrc.convention.kotlin-jvm-library")
  alias(libs.plugins.kotlinPluginSerialization)
  alias(libs.plugins.testBalloon)
}

val generateBuildConfig by tasks.registering {
  val kooglerVersion = libs.versions.koogler.get()
  val outputDir = layout.buildDirectory.dir("generated/koogler/kotlin")
  inputs.property("kooglerVersion", kooglerVersion)
  outputs.dir(outputDir)
  doLast {
    val dir = outputDir.get().asFile.resolve("com/commonsware/koogler/tools")
    dir.mkdirs()
    dir
      .resolve("GeneratedConfig.kt")
      .writeText("package com.commonsware.koogler.tools\n\ninternal const val KOOGLER_VERSION = \"$kooglerVersion\"\n")
  }
}

kotlin.sourceSets["main"].kotlin.srcDir(tasks.named("generateBuildConfig"))

dependencies {
  api(libs.koog.agents)
  api(libs.kotlinxSerializationCore)
  implementation(libs.ktor.client.core)
  implementation(libs.khtmltomarkdown)
  implementation(libs.ksoup)
  testImplementation(libs.ktor.client.mock)
  testImplementation(libs.testBalloon.core)
  testImplementation(libs.testBalloon.kotest)
}

kotlin { explicitApi = ExplicitApiMode.Strict }

koverGate {
  minBranchCoverage.set(68)
  minClassCoverage.set(100)
  minInstructionCoverage.set(90)
  minLineCoverage.set(98)
  minMethodCoverage.set(100)
}
