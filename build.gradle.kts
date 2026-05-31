plugins {
  id("org.jetbrains.dokka")
  id("org.jetbrains.kotlinx.kover")
  id("com.commonsware.kovergate")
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

dokka {
  moduleName = "Knosh"
}

kover {
  reports {
    total {
      html { title = "Knosh Coverage" }
      xml {}
    }
  }
}

koverGate {
  minBranchCoverage.set(81)
  minClassCoverage.set(96)
  minInstructionCoverage.set(92)
  minLineCoverage.set(98)
  minMethodCoverage.set(96)
}
