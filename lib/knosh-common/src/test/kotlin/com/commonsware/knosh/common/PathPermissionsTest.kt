package com.commonsware.knosh.common

import de.infix.testBalloon.framework.core.testSuite
import io.kotest.matchers.shouldBe
import okio.Path.Companion.toPath

val PathPermissionsTest by testSuite {
  val home = System.getProperty("user.home")
  val userHome = home.toPath()
  val workingDir = "/work".toPath()

  // expandHome

  test("expandHome converts tilde to home directory") { expandHome("~") shouldBe home }

  test("expandHome converts tilde-slash to home directory") { expandHome("~/foo/bar") shouldBe "$home/foo/bar" }

  test("expandHome converts \$HOME to home directory") { expandHome("\$HOME") shouldBe home }

  test("expandHome converts \$HOME-slash to home directory") { expandHome("\$HOME/foo/bar") shouldBe "$home/foo/bar" }

  test("expandHome leaves other paths unchanged") {
    expandHome("/absolute/path") shouldBe "/absolute/path"
    expandHome("relative/path") shouldBe "relative/path"
  }

  // Relative paths under workingDir

  test("relative path is allowed regardless of rules") {
    val rules = mapOf("$home/projects/*" to false)

    isPathAllowed("src/main/Foo.kt", rules, workingDir, userHome) shouldBe true
  }

  test("relative path is allowed even with no rules") {
    isPathAllowed("build/output.txt", emptyMap(), workingDir, userHome) shouldBe true
  }

  // Containment

  test("absolute path inside workingDir is allowed with no rule") {
    isPathAllowed("/work/src/main/Foo.kt", emptyMap(), workingDir, userHome) shouldBe true
  }

  test("relative path with .. segments escaping workingDir is denied when no rule matches") {
    isPathAllowed("../../etc/passwd", emptyMap(), workingDir, userHome) shouldBe false
  }

  test("absolute path with .. segments escaping workingDir is denied when no rule matches") {
    isPathAllowed("/work/../../etc/passwd", emptyMap(), workingDir, userHome) shouldBe false
  }

  // No rules

  test("absolute path outside workingDir with no rules is denied") {
    isPathAllowed("$home/projects/foo.kt", emptyMap(), workingDir, userHome) shouldBe false
  }

  // Allow rules

  test("absolute path matching an allow rule is allowed") {
    val rules = mapOf("$home/projects/*" to true)

    isPathAllowed("$home/projects/foo.kt", rules, workingDir, userHome) shouldBe true
  }

  test("absolute path not matching any rule is denied") {
    val rules = mapOf("$home/projects/*" to true)

    isPathAllowed("$home/other/foo.kt", rules, workingDir, userHome) shouldBe false
  }

  // Deny rules

  test("absolute path matching a deny rule is denied") {
    val rules = mapOf("$home/projects/*" to false)

    isPathAllowed("$home/projects/foo.kt", rules, workingDir, userHome) shouldBe false
  }

  // Deny wins

  test("deny wins when both allow and deny rules match") {
    val rules = mapOf("$home/projects/*" to true, "$home/projects/secret*" to false)

    isPathAllowed("$home/projects/secretfile.kt", rules, workingDir, userHome) shouldBe false
  }

  test("allow wins when only allow rule matches") {
    val rules = mapOf("$home/projects/*" to true, "$home/projects/secret*" to false)

    isPathAllowed("$home/projects/normal.kt", rules, workingDir, userHome) shouldBe true
  }

  // Tilde expansion of received path

  test("received path starting with tilde is expanded before matching") {
    val rules = mapOf("$home/projects/*" to true)

    isPathAllowed("~/projects/foo.kt", rules, workingDir, userHome) shouldBe true
  }

  test("received path starting with \$HOME is expanded before matching") {
    val rules = mapOf("$home/projects/*" to true)

    isPathAllowed("\$HOME/projects/foo.kt", rules, workingDir, userHome) shouldBe true
  }

  // Wildcard: * matches zero or more characters

  test("star matches zero characters") {
    val rules = mapOf("$home/projects/foo*" to true)

    isPathAllowed("$home/projects/foo", rules, workingDir, userHome) shouldBe true
  }

  test("star matches multiple characters including path separators") {
    val rules = mapOf("$home/projects/*" to true)

    isPathAllowed("$home/projects/a/b/c.kt", rules, workingDir, userHome) shouldBe true
  }

  // Wildcard: ? matches exactly one character

  test("question mark matches exactly one character") {
    val rules = mapOf("$home/projects/fo?" to true)

    isPathAllowed("$home/projects/foo", rules, workingDir, userHome) shouldBe true
  }

  test("question mark does not match zero characters") {
    val rules = mapOf("$home/projects/fo?" to true)

    isPathAllowed("$home/projects/fo", rules, workingDir, userHome) shouldBe false
  }

  test("question mark does not match two characters") {
    val rules = mapOf("$home/projects/fo?" to true)

    isPathAllowed("$home/projects/fooo", rules, workingDir, userHome) shouldBe false
  }

  // Literal matching

  test("exact path match with no wildcards works") {
    val rules = mapOf("$home/projects/foo.kt" to true)

    isPathAllowed("$home/projects/foo.kt", rules, workingDir, userHome) shouldBe true
  }

  test("regex special characters in pattern are treated as literals") {
    val rules = mapOf("$home/projects/foo.bar" to true)

    // The dot in "foo.bar" must match only a literal dot, not any character.
    isPathAllowed("$home/projects/fooXbar", rules, workingDir, userHome) shouldBe false
  }

  // resolvePermissionPattern

  test("bare star pattern is left verbatim") { resolvePermissionPattern("*", workingDir, userHome) shouldBe "*" }

  test("leading-slash star pattern is left verbatim") {
    resolvePermissionPattern("*/src/*", workingDir, userHome) shouldBe "*/src/*"
  }

  test("leading question mark pattern is left verbatim") {
    resolvePermissionPattern("?foo/*", workingDir, userHome) shouldBe "?foo/*"
  }

  test("absolute pattern is normalized only") {
    resolvePermissionPattern("/work/src/*", workingDir, userHome) shouldBe "/work/src/*"
  }

  test("absolute pattern with dot segments is normalized") {
    resolvePermissionPattern("/work/src/../lib/*", workingDir, userHome) shouldBe "/work/lib/*"
  }

  test("tilde pattern is home-expanded and normalized") {
    resolvePermissionPattern("~/notes/*", workingDir, userHome) shouldBe "$home/notes/*"
  }

  test("\$HOME pattern is home-expanded and normalized") {
    resolvePermissionPattern("\$HOME/notes/*", workingDir, userHome) shouldBe "$home/notes/*"
  }

  test("relative pattern resolves against working directory") {
    resolvePermissionPattern("src/*", workingDir, userHome) shouldBe "/work/src/*"
  }

  test("relative pattern with dot prefix resolves against working directory") {
    resolvePermissionPattern("./src/*", workingDir, userHome) shouldBe "/work/src/*"
  }

  test("empty pattern resolves to the working directory") {
    resolvePermissionPattern("", workingDir, userHome) shouldBe "/work"
  }

  test("pattern with no slash resolves against working directory") {
    resolvePermissionPattern("notes.txt", workingDir, userHome) shouldBe "/work/notes.txt"
  }
}
