plugins {
  base
  id("com.commonsware.kovergate")
  id("com.ncorti.ktfmt.gradle")
  id("com.squareup.sort-dependencies")
  id("org.jetbrains.kotlinx.kover")
  id("nl.littlerobots.version-catalog-update") version "1.1.0"
}

dependencies {
  kover(project(":functional-tests"))
  kover(project(":knosh-cli"))
  kover(project(":lib:knosh-agents"))
  kover(project(":lib:knosh-api"))
  kover(project(":lib:knosh-commands"))
  kover(project(":lib:knosh-common"))
  kover(project(":lib:knosh-tools"))
}

// ktfmt's Scripts source set walks the whole project directory looking for *.kts files via
// project.fileTree(projectDir), which stats every entry regardless of extension. .ai-jail is a
// sandbox artifact with permissions that make it unreadable even by this process, so it must be
// excluded from that walk at the Ant DirectoryScanner level (the only hook ktfmt's Scripts task
// exposes) rather than via ktfmt's own srcSetPathExclusionPattern, which does not apply to it.
org.apache.tools.ant.DirectoryScanner.addDefaultExclude(".ai-jail")

ktfmt {
  googleStyle()
  maxWidth.set(120)
}

sortDependencies {
  insertBlankLines = true
  check(true)
}

tasks.named("check") { dependsOn("checkSortDependencies", "ktfmtCheck", "koverGateReport") }

val formatTasks = listOf("ktfmtFormat", "sortDependencies")

tasks.register("cleanup") {
  description = "Perform mechanical reformatting, then check the project"
  dependsOn(formatTasks + "check")
}

tasks.named("check") { mustRunAfter(formatTasks) }

kover {
  reports {
    filters {
      excludes {
        // Match the per-module exclusion in the kotlin-jvm convention plugin so the aggregated total
        // report also omits kotlinx.serialization-generated code. Root-level filters are not inherited
        // from subprojects, so the exclusion must be repeated here for the merged report.
        annotatedBy("kotlinx.serialization.Serializable")
        classes("*\$\$serializer")
      }
    }
    total {
      html { title = "Knosh Coverage" }
      xml {}
    }
  }
}
