// The code in this file is a convention plugin - a Gradle mechanism for sharing reusable build logic.
// `buildSrc` is a Gradle-recognized directory and every plugin there will be easily available in the rest of the build.
package buildsrc.convention

import dev.detekt.gradle.extensions.FailOnSeverity
import org.gradle.api.tasks.testing.logging.TestLogEvent

plugins {
  // Apply the ktfmt plugin to enforce consistent Kotlin formatting.
  id("com.ncorti.ktfmt.gradle")
  // Apply the Detekt plugin for static analysis.
  id("dev.detekt")
  // Apply the Detektifier plugin for Detekt violations reporting.
  id("com.commonsware.detektifier")
  // Apply the Dokka plugin for API documentation generation.
  id("org.jetbrains.dokka")
  // Apply the Kotlin JVM plugin to add support for Kotlin in JVM projects.
  kotlin("jvm")
  // Apply the Kover plugin for code coverage.
  id("org.jetbrains.kotlinx.kover")
  // Apply the koverGate plugin for coverage threshold enforcement.
  id("com.commonsware.kovergate")
  // Apply the sort-dependencies plugin to enforce dependency ordering.
  id("com.squareup.sort-dependencies")
}

detekt {
  config.setFrom(rootProject.files("config/detekt/detekt.yml"))
  failOnSeverity = FailOnSeverity.Warning
}

ktfmt {
  googleStyle()
  maxWidth.set(120)
}

sortDependencies {
  insertBlankLines = true
  check(true)
}

kover {
  reports {
    filters {
      excludes {
        // Exclude code the kotlinx.serialization compiler plugin generates for @Serializable types
        // (synthetic deserialization constructor, write$Self, the generated $serializer class, etc.).
        // That code is not authored here and need not be covered by our tests. annotatedBy matches the
        // @Serializable class itself; the "*$serializer" pattern catches the separate generated companion
        // serializer class, which does not carry the annotation.
        annotatedBy("kotlinx.serialization.Serializable")
        classes("*\$\$serializer")
      }
    }
  }
}

kotlin {
  // Use a specific Java version to make it easier to work in different environments.
  jvmToolchain(21)
}

val detektAnalysisTasks = tasks.withType<Task>().matching {
  it.name.startsWith("detekt") &&
    !it.name.startsWith("detektAll") &&
    !it.name.startsWith("detektGenerateConfig") &&
    !it.name.startsWith("detektBaseline")
}

tasks.register("detektAll") {
  dependsOn(detektAnalysisTasks)
}

tasks.named("check") {
  dependsOn(detektAnalysisTasks)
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
