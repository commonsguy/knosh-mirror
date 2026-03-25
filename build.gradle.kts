plugins {
    id("org.jetbrains.dokka")
    id("org.jetbrains.kotlinx.kover")
}

dependencies {
    dokka(project(":koogler-cli"))
    dokka(project(":lib:koogler-api"))
    dokka(project(":lib:koogler-tools"))
    kover(project(":koogler-cli"))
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
