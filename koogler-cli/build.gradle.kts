plugins {
  id("buildsrc.convention.kotlin-jvm")
  application
  alias(libs.plugins.shadow)
  alias(libs.plugins.testBalloon)
}

dependencies {
  implementation(libs.clikt)
  implementation(libs.cliktMarkdown)
  implementation(libs.kmpLoggerCoroutines)
  implementation(project(":lib:koogler-api"))
  runtimeOnly(libs.slf4jNop)
  testImplementation(libs.testBalloon.core)
  testImplementation(libs.testBalloon.kotest)
}

application { mainClass = "com.commonsware.koogler.app.KooglerCommandKt" }

tasks.named<com.github.jengelman.gradle.plugins.shadow.tasks.ShadowJar>("shadowJar") {
  archiveBaseName.set("koogler")
  archiveClassifier.set("all")
  archiveVersion.set("")
  manifest { attributes["Implementation-Version"] = libs.versions.koogler.get() }
}

koverGate {
  minBranchCoverage.set(69)
  minClassCoverage.set(81)
  minInstructionCoverage.set(80)
  minLineCoverage.set(87)
  minMethodCoverage.set(85)
}
