plugins {
  id("org.jetbrains.dokka")
  id("org.jetbrains.kotlinx.kover")
  id("com.commonsware.kovergate")
}

dependencies {
  dokka(project(":koogler-cli"))
  dokka(project(":lib:koogler-api"))
  dokka(project(":lib:koogler-tools"))
  kover(project(":functional-tests"))
  kover(project(":koogler-cli"))
  kover(project(":lib:koogler-agents"))
  kover(project(":lib:koogler-api"))
  kover(project(":lib:koogler-tools"))
}

dokka {
  moduleName = "Koogler"
}

kover {
  reports {
    total {
      html { title = "Koogler Coverage" }
      xml {}
    }
  }
}

koverGate {
  minBranchCoverage.set(76)
  minClassCoverage.set(97)
  minInstructionCoverage.set(91)
  minLineCoverage.set(97)
  minMethodCoverage.set(96)
}
