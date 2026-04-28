package com.commonsware.koogler.api

import de.infix.testBalloon.framework.core.testSuite
import io.kotest.matchers.collections.shouldContainAll
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe

val ToolIdsTest by testSuite {
  test("readOnlyToolIds contains all expected read-only tool IDs") {
    readOnlyToolIds shouldHaveSize 7
    readOnlyToolIds shouldContainAll
      listOf("file-info", "get-working-directory", "glob", "grep", "list-directory-tree", "text-read", "web-fetch")
  }

  test("writeCapableToolIds contains all expected write-capable tool IDs") {
    writeCapableToolIds shouldHaveSize 5
    writeCapableToolIds shouldContainAll
      listOf("create-directory", "delete-file", "move-content", "text-edit", "text-write")
  }

  test("readOnlyToolIds and writeCapableToolIds are disjoint") {
    readOnlyToolIds.none { it in writeCapableToolIds } shouldBe true
  }

  test("allToolIds is the sorted union of readOnlyToolIds and writeCapableToolIds") {
    allToolIds shouldBe (readOnlyToolIds + writeCapableToolIds).sorted()
  }

  test("allToolIds contains 12 tools total") { allToolIds shouldHaveSize 12 }

  test("readOnlyToolIds is sorted alphabetically") { readOnlyToolIds shouldBe readOnlyToolIds.sorted() }

  test("writeCapableToolIds is sorted alphabetically") { writeCapableToolIds shouldBe writeCapableToolIds.sorted() }
}
