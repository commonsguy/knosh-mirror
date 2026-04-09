import org.jetbrains.kotlin.gradle.dsl.ExplicitApiMode

plugins {
  id("buildsrc.convention.kotlin-jvm-library")
  alias(libs.plugins.testBalloon)
}

dependencies {
  api(libs.kotlinxCoroutinesCore)
  implementation(project(":lib:koogler-agents"))
  testImplementation(libs.testBalloon.core)
  testImplementation(libs.testBalloon.kotest)
  testImplementation(testFixtures(project(":lib:koogler-agents")))
}

kotlin { explicitApi = ExplicitApiMode.Strict }

koverGate {
  minLineCoverage.set(57)
  minBranchCoverage.set(50)
  minInstructionCoverage.set(58)
  minMethodCoverage.set(40)
  minClassCoverage.set(50)
}
