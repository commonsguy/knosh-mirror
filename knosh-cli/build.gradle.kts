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

  // Mordant probes terminal backends via a single ServiceLoader file
  // (META-INF/services/com.github.ajalt.mordant.terminal.TerminalInterfaceProvider) whose entries
  // come from each backend artifact. mergeServiceFiles() unions those registrations across all
  // dependencies so the FFM backend we keep stays registered instead of being clobbered by whichever
  // backend jar happens to be merged last.
  mergeServiceFiles()

  // Drop the terminal backends Knosh does not use, at the artifact level so their classes, native
  // libraries, AND their ServiceLoader registrations all go together — leaving a dangling
  // registration is what raised ServiceConfigurationError. Mordant is used only for Clikt help/
  // Markdown rendering (no raw-mode input), so the pure-JVM FFM backend (mordant-jvm-ffm) is enough:
  //   - mordant-jvm-jna + net.java.dev.jna:jna bundle large per-platform native libraries.
  //   - mordant-jvm-graal-ffi is for GraalVM native-image, not the JVM fat JAR.
  dependencies {
    exclude(dependency("com.github.ajalt.mordant:mordant-jvm-jna-jvm"))
    exclude(dependency("com.github.ajalt.mordant:mordant-jvm-graal-ffi-jvm"))
    exclude(dependency("net.java.dev.jna:jna"))
  }

  // Jackson: Koog ships serialization-jackson as an opt-in alternative to KotlinxSerializer.
  // Knosh always uses KotlinxSerializer (the default), so Jackson is never instantiated.
  exclude("com/fasterxml/**")
  exclude("META-INF/services/com.fasterxml.*")
}

koverGate {
  minBranchCoverage.set(93)
  minClassCoverage.set(100)
  minInstructionCoverage.set(96)
  minLineCoverage.set(98)
  minMethodCoverage.set(97)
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
