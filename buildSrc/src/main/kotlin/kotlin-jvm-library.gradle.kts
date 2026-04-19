// Convention plugin for JVM library modules. Extends kotlin-jvm with Detekt library rules.
// `buildSrc` is a Gradle-recognized directory and every plugin there will be easily available in the rest of the build.
package buildsrc.convention

plugins {
    id("buildsrc.convention.kotlin-jvm")
    id("dev.drewhamilton.poko")
}

val libs = extensions.getByType<VersionCatalogsExtension>().named("libs")

dependencies {
    api(libs.findLibrary("pokoAnnotations").get())
    detektPlugins(libs.findLibrary("detektRulesLibraries").get())
}
