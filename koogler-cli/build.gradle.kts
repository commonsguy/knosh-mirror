plugins {
  id("buildsrc.convention.kotlin-jvm")
  application
  alias(libs.plugins.shadow)
}

dependencies {
  implementation(libs.clikt)
  implementation(libs.koog.agents)
  implementation(project(":utils"))
  runtimeOnly(libs.slf4jNop)
}

application { mainClass = "com.commonsware.koogler.app.KooglerCommandKt" }
