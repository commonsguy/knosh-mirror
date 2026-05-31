package com.commonsware.knosh.common

import de.infix.testBalloon.framework.core.testSuite
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe

val FrontmatterTest by testSuite {
  test("extractFrontmatter returns null when no frontmatter is present") {
    extractFrontmatter("just a body, no frontmatter").shouldBeNull()
  }

  test("extractFrontmatter splits frontmatter and body") {
    val content =
      """
      ---
      key: value
      ---
      body line 1
      body line 2
      """
        .trimIndent()

    val (front, body) = extractFrontmatter(content)!!

    front shouldBe "key: value"
    body shouldBe "body line 1\nbody line 2"
  }

  test("extractFrontmatter returns null when only a single `---` fence is present") {
    extractFrontmatter("---\nkey: value\nno closing fence").shouldBeNull()
  }
}
