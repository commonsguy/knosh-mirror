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
  implementation(libs.ktm)
  implementation(libs.okio)
  implementation(project(":lib:knosh-agents"))
  implementation(project(":lib:knosh-api"))
  runtimeOnly(libs.slf4jNop)
  testImplementation(libs.okio.fakefilesystem)
  testImplementation(libs.testBalloon.core)
  testImplementation(libs.testBalloon.kotest)
}

application { mainClass = "com.commonsware.knosh.app.KnoshCommandKt" }

tasks.named<com.github.jengelman.gradle.plugins.shadow.tasks.ShadowJar>("shadowJar") {
  archiveBaseName.set("knosh")
  archiveClassifier.set("all")
  archiveVersion.set("")
  manifest { attributes["Implementation-Version"] = libs.versions.knosh.get() }
}

koverGate {
  minBranchCoverage.set(86)
  minClassCoverage.set(86)
  minInstructionCoverage.set(87)
  minLineCoverage.set(94)
  minMethodCoverage.set(88)
}

val validateBundledCommands by
  tasks.registering(ValidateBundledCommands::class) {
    bundledCommandsDir.set(layout.projectDirectory.dir("src/main/resources/knosh/bundled-commands"))
  }

tasks.named("check") {
  dependsOn(validateBundledCommands)
  finalizedBy(tasks.named("koverGateReport"))
}
