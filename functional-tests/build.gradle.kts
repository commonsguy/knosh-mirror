plugins {
  id("buildsrc.convention.kotlin-jvm")
  alias(libs.plugins.testBalloon)
}

dependencies {
  testImplementation(libs.testBalloon.core)
  testImplementation(libs.testBalloon.kotest)
  testImplementation(libs.slf4jNop)
  testImplementation(project(":lib:koogler-agents"))
  testImplementation(project(":lib:koogler-api"))
}

tasks.named<Test>("test") { workingDir = projectDir }

koverGate {
  minBranchCoverage.set(0)
  minClassCoverage.set(0)
  minInstructionCoverage.set(0)
  minLineCoverage.set(0)
  minMethodCoverage.set(0)
}
