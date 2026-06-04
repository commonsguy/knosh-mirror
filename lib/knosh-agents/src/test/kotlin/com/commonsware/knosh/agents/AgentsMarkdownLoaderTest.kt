package com.commonsware.knosh.agents

import de.infix.testBalloon.framework.core.testSuite
import io.kotest.matchers.shouldBe
import okio.Path.Companion.toPath
import okio.fakefilesystem.FakeFileSystem

val AgentsMarkdownLoaderTest by testSuite {
  fun FakeFileSystem.writeGlobal(configDir: okio.Path, content: String) {
    createDirectories(configDir)
    write(configDir / "AGENTS.md") { writeUtf8(content) }
  }

  fun FakeFileSystem.writeLocal(workingDir: okio.Path, content: String) {
    createDirectories(workingDir)
    write(workingDir / "AGENTS.md") { writeUtf8(content) }
  }

  val configDir = "/test/config".toPath()
  val workingDir = "/test/work".toPath()

  // ── loadAgentsMarkdown ────────────────────────────────────────────────────

  test("returns empty list when neither file exists") {
    val fs = FakeFileSystem()
    val result = loadAgentsMarkdown(configDir, workingDir, fs)

    result shouldBe emptyList()
  }

  test("returns global body when only global file exists") {
    val fs = FakeFileSystem()

    fs.writeGlobal(configDir, "Always be concise.")

    val result = loadAgentsMarkdown(configDir, workingDir, fs)

    result shouldBe listOf("Always be concise.")
  }

  test("returns local body when only local file exists") {
    val fs = FakeFileSystem()

    fs.writeLocal(workingDir, "Prefer short answers.")

    val result = loadAgentsMarkdown(configDir, workingDir, fs)

    result shouldBe listOf("Prefer short answers.")
  }

  test("returns global first then local when both files exist") {
    val fs = FakeFileSystem()

    fs.writeGlobal(configDir, "Global instructions.")
    fs.writeLocal(workingDir, "Local instructions.")

    val result = loadAgentsMarkdown(configDir, workingDir, fs)

    result shouldBe listOf("Global instructions.", "Local instructions.")
  }

  test("strips frontmatter from global file") {
    val fs = FakeFileSystem()

    fs.writeGlobal(configDir, "---\nkey: value\n---\nGlobal body.")

    val result = loadAgentsMarkdown(configDir, workingDir, fs)

    result shouldBe listOf("Global body.")
  }

  test("strips frontmatter from local file") {
    val fs = FakeFileSystem()

    fs.writeLocal(workingDir, "---\nkey: value\n---\nLocal body.")

    val result = loadAgentsMarkdown(configDir, workingDir, fs)

    result shouldBe listOf("Local body.")
  }

  test("uses full content when global file has no frontmatter") {
    val fs = FakeFileSystem()

    fs.writeGlobal(configDir, "No frontmatter here.")

    val result = loadAgentsMarkdown(configDir, workingDir, fs)

    result shouldBe listOf("No frontmatter here.")
  }

  test("excludes blank global file") {
    val fs = FakeFileSystem()

    fs.writeGlobal(configDir, "   \n  ")
    fs.writeLocal(workingDir, "Local content.")

    val result = loadAgentsMarkdown(configDir, workingDir, fs)

    result shouldBe listOf("Local content.")
  }

  test("excludes blank local file") {
    val fs = FakeFileSystem()

    fs.writeGlobal(configDir, "Global content.")
    fs.writeLocal(workingDir, "   \n  ")

    val result = loadAgentsMarkdown(configDir, workingDir, fs)

    result shouldBe listOf("Global content.")
  }

  test("returns empty list when both files are blank") {
    val fs = FakeFileSystem()

    fs.writeGlobal(configDir, "   ")
    fs.writeLocal(workingDir, "   ")

    val result = loadAgentsMarkdown(configDir, workingDir, fs)

    result shouldBe emptyList()
  }

  // ── assembleSystemPrompt ──────────────────────────────────────────────────

  test("single part is returned as-is") {
    val result = assembleSystemPrompt(listOf("You are a helpful assistant."))

    result shouldBe "You are a helpful assistant."
  }

  test("two parts are joined with horizontal rule separator") {
    val result = assembleSystemPrompt(listOf("Part one.", "Part two."))

    result shouldBe "Part one.\n---\nPart two."
  }

  test("three parts are joined with horizontal rule separator") {
    val result = assembleSystemPrompt(listOf("Agent prompt.", "Global.", "Local."))

    result shouldBe "Agent prompt.\n---\nGlobal.\n---\nLocal."
  }

  test("blank parts are filtered out") {
    val result = assembleSystemPrompt(listOf("First.", "", "Third."))

    result shouldBe "First.\n---\nThird."
  }

  test("all blank parts returns empty string") {
    val result = assembleSystemPrompt(listOf("", "  ", "\n"))

    result shouldBe ""
  }

  test("empty list returns empty string") {
    val result = assembleSystemPrompt(emptyList())

    result shouldBe ""
  }

  test("file with frontmatter but blank body is excluded from results") {
    val fs = FakeFileSystem()

    fs.writeGlobal(
      configDir,
      """
      ---
      key: value
      ---
      """
        .trimIndent(),
    )

    val result = loadAgentsMarkdown(configDir, workingDir, fs)

    result shouldBe emptyList()
  }
}
