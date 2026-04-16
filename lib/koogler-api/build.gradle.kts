import org.jetbrains.kotlin.gradle.dsl.ExplicitApiMode

plugins {
  id("buildsrc.convention.kotlin-jvm-library")
  alias(libs.plugins.testBalloon)
}

dependencies {
  api(libs.kmpLogger)
  api(libs.kotlinxCoroutinesCore)
  implementation(project(":lib:koogler-agents"))
  testImplementation(libs.kmpLogger)
  testImplementation(libs.testBalloon.core)
  testImplementation(libs.testBalloon.kotest)
  testImplementation(testFixtures(project(":lib:koogler-agents")))
}

kotlin { explicitApi = ExplicitApiMode.Strict }

koverGate {
  minLineCoverage.set(100)
  minBranchCoverage.set(50)
  minInstructionCoverage.set(98)
  minMethodCoverage.set(100)
  minClassCoverage.set(100)
}
