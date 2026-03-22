plugins {
    id("buildsrc.convention.kotlin-jvm")
    application
}

dependencies {
    implementation(libs.clikt)
    implementation(libs.koog.agents)
    implementation(project(":utils"))
}

application {
    mainClass = "com.commonsware.koogler.app.AppKt"
}

