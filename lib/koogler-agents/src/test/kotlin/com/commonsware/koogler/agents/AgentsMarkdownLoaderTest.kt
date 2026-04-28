package com.commonsware.koogler.agents

import de.infix.testBalloon.framework.core.testSuite
import io.kotest.matchers.shouldBe
import java.nio.file.Files
import kotlin.io.path.writeText

val AgentsMarkdownLoaderTest by testSuite {
  fun createDirs() =
    Pair(Files.createTempDirectory("koogler-agents-md-config"), Files.createTempDirectory("koogler-agents-md-work"))

  fun writeGlobal(configDir: java.nio.file.Path, content: String) = configDir.resolve("AGENTS.md").writeText(content)

  fun writeLocal(workingDir: java.nio.file.Path, content: String) = workingDir.resolve("AGENTS.md").writeText(content)

  // ── loadAgentsMarkdown ────────────────────────────────────────────────────

  test("returns empty list when neither file exists") {
    val (configDir, workingDir) = createDirs()
    val result = loadAgentsMarkdown(configDir, workingDir)

    result shouldBe emptyList()
  }

  test("returns global body when only global file exists") {
    val (configDir, workingDir) = createDirs()
    writeGlobal(configDir, "Always be concise.")

    val result = loadAgentsMarkdown(configDir, workingDir)

    result shouldBe listOf("Always be concise.")
  }

  test("returns local body when only local file exists") {
    val (configDir, workingDir) = createDirs()
    writeLocal(workingDir, "Prefer short answers.")

    val result = loadAgentsMarkdown(configDir, workingDir)

    result shouldBe listOf("Prefer short answers.")
  }

  test("returns global first then local when both files exist") {
    val (configDir, workingDir) = createDirs()
    writeGlobal(configDir, "Global instructions.")
    writeLocal(workingDir, "Local instructions.")

    val result = loadAgentsMarkdown(configDir, workingDir)

    result shouldBe listOf("Global instructions.", "Local instructions.")
  }

  test("strips frontmatter from global file") {
    val (configDir, workingDir) = createDirs()
    writeGlobal(configDir, "---\nkey: value\n---\nGlobal body.")

    val result = loadAgentsMarkdown(configDir, workingDir)

    result shouldBe listOf("Global body.")
  }

  test("strips frontmatter from local file") {
    val (configDir, workingDir) = createDirs()
    writeLocal(workingDir, "---\nkey: value\n---\nLocal body.")

    val result = loadAgentsMarkdown(configDir, workingDir)

    result shouldBe listOf("Local body.")
  }

  test("uses full content when global file has no frontmatter") {
    val (configDir, workingDir) = createDirs()
    writeGlobal(configDir, "No frontmatter here.")

    val result = loadAgentsMarkdown(configDir, workingDir)

    result shouldBe listOf("No frontmatter here.")
  }

  test("excludes blank global file") {
    val (configDir, workingDir) = createDirs()
    writeGlobal(configDir, "   \n  ")
    writeLocal(workingDir, "Local content.")

    val result = loadAgentsMarkdown(configDir, workingDir)

    result shouldBe listOf("Local content.")
  }

  test("excludes blank local file") {
    val (configDir, workingDir) = createDirs()
    writeGlobal(configDir, "Global content.")
    writeLocal(workingDir, "   \n  ")

    val result = loadAgentsMarkdown(configDir, workingDir)

    result shouldBe listOf("Global content.")
  }

  test("returns empty list when both files are blank") {
    val (configDir, workingDir) = createDirs()
    writeGlobal(configDir, "   ")
    writeLocal(workingDir, "   ")

    val result = loadAgentsMarkdown(configDir, workingDir)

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
    val (configDir, workingDir) = createDirs()
    writeGlobal(
      configDir,
      """
      ---
      key: value
      ---
      """
        .trimIndent(),
    )

    val result = loadAgentsMarkdown(configDir, workingDir)

    result shouldBe emptyList()
  }
}
