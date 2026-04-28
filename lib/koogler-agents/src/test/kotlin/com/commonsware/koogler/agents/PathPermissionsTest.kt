package com.commonsware.koogler.agents

import de.infix.testBalloon.framework.core.testSuite
import io.kotest.matchers.shouldBe

val PathPermissionsTest by testSuite {
  val home = System.getProperty("user.home")

  // expandHome

  test("expandHome converts tilde to home directory") { expandHome("~") shouldBe home }

  test("expandHome converts tilde-slash to home directory") { expandHome("~/foo/bar") shouldBe "$home/foo/bar" }

  test("expandHome converts \$HOME to home directory") { expandHome("\$HOME") shouldBe home }

  test("expandHome converts \$HOME-slash to home directory") { expandHome("\$HOME/foo/bar") shouldBe "$home/foo/bar" }

  test("expandHome leaves other paths unchanged") {
    expandHome("/absolute/path") shouldBe "/absolute/path"
    expandHome("relative/path") shouldBe "relative/path"
  }

  // Relative paths

  test("relative path is always allowed regardless of rules") {
    val rules = mapOf("$home/projects/*" to false)

    isPathAllowed("src/main/Foo.kt", rules) shouldBe true
  }

  test("relative path is allowed even with no rules") { isPathAllowed("build/output.txt", emptyMap()) shouldBe true }

  // No rules

  test("absolute path with no rules is denied") { isPathAllowed("$home/projects/foo.kt", emptyMap()) shouldBe false }

  // Allow rules

  test("absolute path matching an allow rule is allowed") {
    val rules = mapOf("$home/projects/*" to true)

    isPathAllowed("$home/projects/foo.kt", rules) shouldBe true
  }

  test("absolute path not matching any rule is denied") {
    val rules = mapOf("$home/projects/*" to true)

    isPathAllowed("$home/other/foo.kt", rules) shouldBe false
  }

  // Deny rules

  test("absolute path matching a deny rule is denied") {
    val rules = mapOf("$home/projects/*" to false)

    isPathAllowed("$home/projects/foo.kt", rules) shouldBe false
  }

  // Deny wins

  test("deny wins when both allow and deny rules match") {
    val rules = mapOf("$home/projects/*" to true, "$home/projects/secret*" to false)

    isPathAllowed("$home/projects/secretfile.kt", rules) shouldBe false
  }

  test("allow wins when only allow rule matches") {
    val rules = mapOf("$home/projects/*" to true, "$home/projects/secret*" to false)

    isPathAllowed("$home/projects/normal.kt", rules) shouldBe true
  }

  // Tilde expansion of received path

  test("received path starting with tilde is expanded before matching") {
    val rules = mapOf("$home/projects/*" to true)

    isPathAllowed("~/projects/foo.kt", rules) shouldBe true
  }

  test("received path starting with \$HOME is expanded before matching") {
    val rules = mapOf("$home/projects/*" to true)

    isPathAllowed("\$HOME/projects/foo.kt", rules) shouldBe true
  }

  // Wildcard: * matches zero or more characters

  test("star matches zero characters") {
    val rules = mapOf("$home/projects/foo*" to true)

    isPathAllowed("$home/projects/foo", rules) shouldBe true
  }

  test("star matches multiple characters including path separators") {
    val rules = mapOf("$home/projects/*" to true)

    isPathAllowed("$home/projects/a/b/c.kt", rules) shouldBe true
  }

  // Wildcard: ? matches exactly one character

  test("question mark matches exactly one character") {
    val rules = mapOf("$home/projects/fo?" to true)

    isPathAllowed("$home/projects/foo", rules) shouldBe true
  }

  test("question mark does not match zero characters") {
    val rules = mapOf("$home/projects/fo?" to true)

    isPathAllowed("$home/projects/fo", rules) shouldBe false
  }

  test("question mark does not match two characters") {
    val rules = mapOf("$home/projects/fo?" to true)

    isPathAllowed("$home/projects/fooo", rules) shouldBe false
  }

  // Literal matching

  test("exact path match with no wildcards works") {
    val rules = mapOf("$home/projects/foo.kt" to true)

    isPathAllowed("$home/projects/foo.kt", rules) shouldBe true
  }

  test("regex special characters in pattern are treated as literals") {
    val rules = mapOf("$home/projects/foo.bar" to true)

    // The dot in "foo.bar" must match only a literal dot, not any character.
    isPathAllowed("$home/projects/fooXbar", rules) shouldBe false
  }
}
