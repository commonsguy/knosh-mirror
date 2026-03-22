plugins {
  id("buildsrc.convention.kotlin-jvm")
  application
  alias(libs.plugins.shadow)
  alias(libs.plugins.testBalloon)
}

dependencies {
  implementation(libs.clikt)
  implementation(project(":lib:koogler-api"))
  runtimeOnly(libs.slf4jNop)
  testImplementation(libs.testBalloon.core)
  testImplementation(libs.testBalloon.kotest)
}

application { mainClass = "com.commonsware.koogler.app.KooglerCommandKt" }
