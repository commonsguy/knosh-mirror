package com.commonsware.knosh.common

import de.infix.testBalloon.framework.core.testSuite
import io.kotest.matchers.maps.shouldContainKey
import io.kotest.matchers.shouldBe
import net.mamoe.yamlkt.Yaml
import okio.Path.Companion.toPath

private fun injectionYamlMap(yaml: String) = Yaml.decodeYamlMapFromString(yaml)

val PathPermissionsInjectionTest by testSuite {
  val workingDir = "/work".toPath()

  test("expandHome uses the injected userHome over the system property") {
    expandHome("~/foo/bar", userHome = "/custom/home") shouldBe "/custom/home/foo/bar"
  }

  test("expandHome with injected userHome expands a bare tilde") {
    expandHome("~", userHome = "/custom/home") shouldBe "/custom/home"
  }

  test("expandHome with injected userHome expands \$HOME") {
    expandHome("\$HOME/projects", userHome = "/custom/home") shouldBe "/custom/home/projects"
  }

  test("isPathAllowed expands the received path with the injected userHome") {
    val rules = mapOf("/custom/home/projects/*" to true)

    isPathAllowed("~/projects/foo.kt", rules, workingDir, userHome = "/custom/home".toPath()) shouldBe true
  }

  test("isPathAllowed denies when the injected userHome does not match the rule") {
    val rules = mapOf("/custom/home/projects/*" to true)

    isPathAllowed("~/projects/foo.kt", rules, workingDir, userHome = "/other/home".toPath()) shouldBe false
  }

  test("parsePermissionsYaml expands an external_directory pattern with the injected userHome") {
    val yaml =
      """
      permission:
        external_directory:
          "~/projects": allow
      """
        .trimIndent()

    val spec = parsePermissionsYaml("Source", null, injectionYamlMap(yaml), userHome = "/custom/home")

    spec.externalDirectories shouldContainKey "/custom/home/projects"
  }
}
