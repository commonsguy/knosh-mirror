package com.commonsware.knosh.commands

import de.infix.testBalloon.framework.core.testSuite
import io.kotest.matchers.comparables.shouldBeGreaterThan
import io.kotest.matchers.comparables.shouldBeLessThan
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe

val SemverTest by testSuite {
  test("parses MAJOR.MINOR.PATCH") {
    val v = Semver.parse("1.2.3")

    v shouldBe Semver(1, 2, 3)
  }

  test("parses 0.0.0") {
    val v = Semver.parse("0.0.0")

    v shouldBe Semver(0, 0, 0)
  }

  test("parses pre-release identifier") {
    val v = Semver.parse("1.0.0-alpha.1")

    v shouldBe Semver(1, 0, 0, prerelease = "alpha.1")
  }

  test("parses build metadata") {
    val v = Semver.parse("1.0.0+sha.abc")

    v shouldBe Semver(1, 0, 0, build = "sha.abc")
  }

  test("parses pre-release and build metadata together") {
    val v = Semver.parse("1.0.0-rc.1+sha.abc")

    v shouldBe Semver(1, 0, 0, prerelease = "rc.1", build = "sha.abc")
  }

  test("parses complex prerelease with multiple segments") {
    val v = Semver.parse("1.0.0-alpha-beta.2.rc.1+metadata.build.3")

    v shouldBe Semver(1, 0, 0, prerelease = "alpha-beta.2.rc.1", build = "metadata.build.3")
  }

  test("rejects empty string") { Semver.parse("").shouldBeNull() }

  test("rejects missing patch") { Semver.parse("1.2").shouldBeNull() }

  test("rejects v prefix") { Semver.parse("v1.2.3").shouldBeNull() }

  test("rejects leading zero in major") { Semver.parse("01.2.3").shouldBeNull() }

  test("rejects leading zeros in minor component") { Semver.parse("1.02.3").shouldBeNull() }

  test("rejects leading zeros in patch component") { Semver.parse("1.2.03").shouldBeNull() }

  test("rejects non-numeric component") { Semver.parse("1.x.3").shouldBeNull() }

  test("rejects trailing garbage") { Semver.parse("1.2.3 ").shouldBeNull() }

  test("rejects negative component") { Semver.parse("1.-2.3").shouldBeNull() }

  test("rejects prerelease with leading zero on numeric identifier") { Semver.parse("1.0.0-01").shouldBeNull() }

  test("-+build input is rejected as invalid semver") { Semver.parse("1.0.0-+build").shouldBeNull() }

  test("rejects trailing text after build metadata") { Semver.parse("1.0.0+build extra").shouldBeNull() }

  test("higher patch is greater") { Semver(1, 0, 1) shouldBeGreaterThan Semver(1, 0, 0) }

  test("higher minor outweighs lower patch") { Semver(1, 1, 0) shouldBeGreaterThan Semver(1, 0, 999) }

  test("higher major outweighs everything") { Semver(2, 0, 0) shouldBeGreaterThan Semver(1, 999, 999) }

  test("pre-release is less than release") { Semver(1, 0, 0, prerelease = "alpha") shouldBeLessThan Semver(1, 0, 0) }

  test("prerelease alpha sorts before prerelease beta") {
    Semver(1, 0, 0, prerelease = "alpha") shouldBeLessThan Semver(1, 0, 0, prerelease = "beta")
  }

  test("numeric prerelease sorts before alphabetic") {
    Semver(1, 0, 0, prerelease = "1") shouldBeLessThan Semver(1, 0, 0, prerelease = "alpha")
  }

  test("more prerelease segments means greater when prefix matches") {
    Semver(1, 0, 0, prerelease = "alpha") shouldBeLessThan Semver(1, 0, 0, prerelease = "alpha.1")
  }

  test("equal versions compare equal") { (Semver(1, 2, 3) compareTo Semver(1, 2, 3)) shouldBe 0 }

  test("build metadata does not affect ordering") {
    (Semver(1, 0, 0, build = "a") compareTo Semver(1, 0, 0, build = "b")) shouldBe 0
  }

  test("toString produces MAJOR.MINOR.PATCH-prerelease+build when both are present") {
    Semver(1, 2, 3, prerelease = "rc.1", build = "sha.abc").toString() shouldBe "1.2.3-rc.1+sha.abc"
  }

  test("release is greater than pre-release (reverse direction)") {
    Semver(1, 0, 0) shouldBeGreaterThan Semver(1, 0, 0, prerelease = "alpha")
  }

  test("alphabetic prerelease sorts after numeric (reverse direction)") {
    Semver(1, 0, 0, prerelease = "alpha") shouldBeGreaterThan Semver(1, 0, 0, prerelease = "1")
  }

  test("two numeric prerelease identifiers are compared numerically") {
    Semver(1, 0, 0, prerelease = "9") shouldBeLessThan Semver(1, 0, 0, prerelease = "10")
  }
}
