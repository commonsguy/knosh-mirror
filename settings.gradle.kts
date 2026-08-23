// The settings file is the entry point of every Gradle build.
// Its primary purpose is to define the subprojects.
// It is also used for some aspects of project-wide configuration, like managing plugins, dependencies, etc.
// https://docs.gradle.org/current/userguide/settings_file_basics.html

dependencyResolutionManagement {
  // Use Maven Central as the default repository (where Gradle will download dependencies) in all subprojects.
  @Suppress("UnstableApiUsage") repositories { mavenCentral() }
}

plugins {
  // Use the Foojay Toolchains plugin to automatically download JDKs required by subprojects.
  id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
}

// ktfmt's Scripts source set walks the whole project directory looking for *.kts files via
// project.fileTree(projectDir), which stats every entry regardless of extension. .ai-jail is a
// sandbox artifact with permissions that make it unreadable even by this process, so it must be
// excluded from that walk at the Ant DirectoryScanner level (the only hook ktfmt's Scripts task
// exposes) rather than via ktfmt's own srcSetPathExclusionPattern, which does not apply to it.
// This must live in the settings script, not a project build script: Ant's default excludes are
// JVM-global state, and Gradle 9 forbids changing them during the build (it fails IntelliJ's
// Tooling-API sync). The settings script runs before that guard's snapshot is taken.
org.apache.tools.ant.DirectoryScanner.addDefaultExclude(".ai-jail")

// The same fileTree(projectDir) walk also descends into every module's build/ output directory,
// which is in constant flux (test classes, the Kover agent jar copied in by koverFindJar, etc.).
// A file the scanner touches mid-write there (or a stale configuration-cache snapshot pointing at
// one since deleted by a clean) fails the whole ktfmtFormatScripts/ktfmtCheckScripts task with
// "Could not read path ...", even though none of it is Kotlin source. Exclude build/ at any depth
// the same way, and for the same reason, as .ai-jail above.
org.apache.tools.ant.DirectoryScanner.addDefaultExclude("**/build")

org.apache.tools.ant.DirectoryScanner.addDefaultExclude("**/build/**")

// Include subprojects in the build.
// If there are changes in only one of the projects, Gradle will rebuild only the one that has changed.
// Learn more about structuring projects with Gradle - https://docs.gradle.org/8.7/userguide/multi_project_builds.html
include(":functional-tests")

include(":knosh-cli")

include(":lib:knosh-api")

include(":lib:knosh-agents")

include(":lib:knosh-commands")

include(":lib:knosh-common")

include(":lib:knosh-tools")

rootProject.name = "knosh"
