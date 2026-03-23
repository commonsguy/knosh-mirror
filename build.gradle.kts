plugins {
    id("org.jetbrains.kotlinx.kover")
}

dependencies {
    kover(project(":koogler-cli"))
    kover(project(":lib:koogler-api"))
    kover(project(":lib:koogler-tools"))
}

kover {
    reports {
        total {
            html { title = "Koogler Coverage" }
            xml {}
        }
    }
}
