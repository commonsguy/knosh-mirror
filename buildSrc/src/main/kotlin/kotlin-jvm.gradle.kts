// The code in this file is a convention plugin - a Gradle mechanism for sharing reusable build logic.
// `buildSrc` is a Gradle-recognized directory and every plugin there will be easily available in the rest of the build.
package buildsrc.convention

import io.gitlab.arturbosch.detekt.Detekt
import org.gradle.api.tasks.testing.logging.TestLogEvent

plugins {
  // Apply the ktfmt plugin to enforce consistent Kotlin formatting.
  id("com.ncorti.ktfmt.gradle")
  // Apply the Detekt plugin for static analysis.
  id("io.gitlab.arturbosch.detekt")
  // Apply the Dokka plugin for API documentation generation.
  id("org.jetbrains.dokka")
  // Apply the Kotlin JVM plugin to add support for Kotlin in JVM projects.
  kotlin("jvm")
  // Apply the Kover plugin for code coverage.
  id("org.jetbrains.kotlinx.kover")
  // Apply the koverGate plugin for coverage threshold enforcement.
  id("com.commonsware.kovergate")
}

detekt {
  config.setFrom(rootProject.files("config/detekt/detekt.yml"))
}

ktfmt {
  googleStyle()
  maxWidth.set(120)
}

kotlin {
  // Use a specific Java version to make it easier to work in different environments.
  jvmToolchain(21)
}

tasks.named("check") {
  dependsOn(tasks.withType<Detekt>())
}

tasks.withType<Test>().configureEach {
  // Configure all test Gradle tasks to use JUnitPlatform.
  useJUnitPlatform()

  // Log information about all test results, not only the failed ones.
  testLogging {
    events(
      TestLogEvent.FAILED,
      TestLogEvent.PASSED,
      TestLogEvent.SKIPPED,
    )
  }
}
