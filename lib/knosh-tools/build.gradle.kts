import org.jetbrains.kotlin.gradle.dsl.ExplicitApiMode

plugins {
  id("buildsrc.convention.kotlin-jvm-library")
  alias(libs.plugins.kotlinPluginSerialization)
  alias(libs.plugins.testBalloon)
}

val generateBuildConfig by tasks.registering {
  val knoshVersion = libs.versions.knosh.get()
  val outputDir = layout.buildDirectory.dir("generated/knosh/kotlin")
  inputs.property("knoshVersion", knoshVersion)
  outputs.dir(outputDir)
  doLast {
    val dir = outputDir.get().asFile.resolve("com/commonsware/knosh/tools")
    dir.mkdirs()
    dir
      .resolve("GeneratedConfig.kt")
      .writeText("package com.commonsware.knosh.tools\n\ninternal const val KNOSH_VERSION = \"$knoshVersion\"\n")
  }
}

kotlin.sourceSets["main"].kotlin.srcDir(tasks.named("generateBuildConfig"))

dependencies {
  api(libs.koog.agents.core) {
    exclude(group = "ai.koog", module = "agents-utils")
    exclude(group = "ai.koog", module = "prompt-markdown")
    exclude(group = "io.ktor", module = "ktor-server-cio")
    exclude(group = "io.ktor", module = "ktor-server-sse")
  }
  api(libs.kotlinxSerializationCore)

  implementation(project(":lib:knosh-common"))
  implementation(libs.khtmltomarkdown)
  implementation(libs.ksoup)
  implementation(libs.ktor.client.core)

  testImplementation(libs.ktor.client.mock)
  testImplementation(libs.okio.fakefilesystem)
  testImplementation(libs.testBalloon.core)
  testImplementation(libs.testBalloon.kotest)
}

kotlin { explicitApi = ExplicitApiMode.Strict }

koverGate {
  minBranchCoverage.set(94)
  minClassCoverage.set(100)
  minInstructionCoverage.set(99)
  minLineCoverage.set(100)
  minMethodCoverage.set(100)
}
