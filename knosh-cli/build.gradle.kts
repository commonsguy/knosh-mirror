plugins {
  id("buildsrc.convention.kotlin-jvm")
  application
  alias(libs.plugins.shadow)
  alias(libs.plugins.testBalloon)
}

dependencies {
  implementation(project(":lib:knosh-agents"))
  implementation(project(":lib:knosh-api"))
  implementation(libs.clikt)
  implementation(libs.cliktMarkdown)
  implementation(libs.kmpLoggerCoroutines)
  implementation(libs.ktm)
  implementation(libs.okio)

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

  // Jackson: Koog ships serialization-jackson as an opt-in alternative to KotlinxSerializer.
  // Knosh always uses KotlinxSerializer (the default), so Jackson is never instantiated.
  exclude("com/fasterxml/**")
  exclude("META-INF/services/com.fasterxml.*")

  // mordant-jvm-jna / JNA: Mordant probes backends via ServiceLoader in preference order
  // (FFM → NativeImage → JNA). Knosh uses Mordant only for Clikt help rendering — no raw-mode
  // input — so the JNA backend and its bundled native libraries are never needed.
  exclude("com/sun/jna/**")
  exclude("META-INF/services/com.github.ajalt.mordant.terminal.terminalinterface.jna.*")
  exclude("com/github/ajalt/mordant/terminal/terminalinterface/jna/**")

  // mordant-jvm-graal-ffi: GraalVM native-image only; not used in the JVM fat-JAR distribution.
  exclude("com/github/ajalt/mordant/terminal/terminalinterface/nativeimage/**")
  exclude("META-INF/services/com.github.ajalt.mordant.terminal.terminalinterface.nativeimage.*")
}

koverGate {
  minBranchCoverage.set(91)
  minClassCoverage.set(87)
  minInstructionCoverage.set(88)
  minLineCoverage.set(96)
  minMethodCoverage.set(89)
}

val processBundledCommands by
  tasks.registering(ProcessBundledCommands::class) {
    bundledCommandsDir.set(layout.projectDirectory.dir("src/main/resources/knosh/bundled-commands"))
    indexFile.set(layout.buildDirectory.file("generated/bundled-commands/knosh/bundled-commands/_index.txt"))
  }

sourceSets["main"].resources.srcDir(layout.buildDirectory.dir("generated/bundled-commands"))

tasks.named("processResources") { dependsOn(processBundledCommands) }

tasks.named("check") {
  dependsOn(processBundledCommands)
  finalizedBy(tasks.named("koverGateReport"))
}
