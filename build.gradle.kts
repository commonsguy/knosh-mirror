plugins {
  id("com.commonsware.kovergate")
  id("com.ncorti.ktfmt.gradle")
  id("com.squareup.sort-dependencies")
  id("org.jetbrains.dokka")
  id("org.jetbrains.kotlinx.kover")
}

dependencies {
  dokka(project(":knosh-cli"))
  dokka(project(":lib:knosh-api"))
  dokka(project(":lib:knosh-commands"))
  dokka(project(":lib:knosh-common"))
  dokka(project(":lib:knosh-tools"))
  kover(project(":functional-tests"))
  kover(project(":knosh-cli"))
  kover(project(":lib:knosh-agents"))
  kover(project(":lib:knosh-api"))
  kover(project(":lib:knosh-commands"))
  kover(project(":lib:knosh-common"))
  kover(project(":lib:knosh-tools"))
}

dokka { moduleName = "Knosh" }

ktfmt {
  googleStyle()
  maxWidth.set(120)
}

sortDependencies {
  insertBlankLines = true
  check(true)
}

tasks.check { dependsOn("checkSortDependencies", "ktfmtCheck", "koverGateReport") }

tasks.register("cleanup") {
  description = "Perform mechanical reformatting, then check the project"
  dependsOn("ktfmtFormat", "sortDependencies")
  finalizedBy("check")
}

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
