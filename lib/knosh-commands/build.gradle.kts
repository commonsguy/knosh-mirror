import org.jetbrains.kotlin.gradle.dsl.ExplicitApiMode

plugins {
  id("buildsrc.convention.kotlin-jvm-library")
  alias(libs.plugins.kotlinPluginSerialization)
  alias(libs.plugins.testBalloon)
}

dependencies {
  api(libs.okio)
  api(project(":lib:knosh-common"))
  implementation(libs.kotlinxSerializationJson)
  implementation(libs.yamlkt)
  testImplementation(libs.okio.fakefilesystem)
  testImplementation(libs.testBalloon.core)
  testImplementation(libs.testBalloon.kotest)
}

kotlin { explicitApi = ExplicitApiMode.Strict }

kover {
  reports {
    filters {
      excludes {
        classes(
          "com.commonsware.knosh.commands.CommandFrontmatter",
          "com.commonsware.knosh.commands.CommandFrontmatter\$*",
          "com.commonsware.knosh.commands.OptionEntryDto",
          "com.commonsware.knosh.commands.OptionEntryDto\$*",
        )
      }
    }
  }
}

koverGate {
  minBranchCoverage.set(97)
  minClassCoverage.set(100)
  minInstructionCoverage.set(99)
  minLineCoverage.set(100)
  minMethodCoverage.set(100)
}

tasks.named("check") { finalizedBy(tasks.named("koverGateReport")) }
