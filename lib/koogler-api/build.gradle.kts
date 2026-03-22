import org.jetbrains.kotlin.gradle.dsl.ExplicitApiMode

plugins { id("buildsrc.convention.kotlin-jvm-library") }

dependencies { implementation(project(":lib:koogler-tools")) }

kotlin { explicitApi = ExplicitApiMode.Strict }
