plugins {
  id("buildsrc.convention.kotlin-jvm")
  alias(libs.plugins.testBalloon)
}

dependencies {
  testImplementation(project(":lib:knosh-agents"))
  testImplementation(project(":lib:knosh-api"))
  testImplementation(libs.koog.agents.test)
  testImplementation(libs.ktor.client.cio)
  testImplementation(libs.ktor.server.cio)
  testImplementation(libs.ktor.server.core)
  testImplementation(libs.okio.fakefilesystem)
  testImplementation(libs.slf4jNop)
  testImplementation(libs.testBalloon.core)
  testImplementation(libs.testBalloon.kotest)
}

tasks.named<Test>("test") { workingDir = projectDir }

koverGate {
  minBranchCoverage.set(0)
  minClassCoverage.set(0)
  minInstructionCoverage.set(0)
  minLineCoverage.set(0)
  minMethodCoverage.set(0)
}
