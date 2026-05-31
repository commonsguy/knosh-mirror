package com.commonsware.knosh.commands

import de.infix.testBalloon.framework.core.testSuite
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.types.instanceOf
import java.nio.file.Files
import kotlin.io.path.writeText

val CommandSpecLoaderTest by testSuite {
  val builtIns = setOf("init", "kdocs", "list-agents", "list-tools", "prompt")

  test("returns empty list when commands dir does not exist") {
    val missing = Files.createTempDirectory("k-cmd").resolve("missing")

    loadCommandSpecs(missing, knownAgentIds = setOf("a"), reservedNames = builtIns).shouldBeEmpty()
  }

  test("returns empty list when dir has no .md files") {
    val dir = Files.createTempDirectory("k-cmd")
    dir.resolve("README.txt").writeText("not a command")

    loadCommandSpecs(dir, knownAgentIds = setOf("a"), reservedNames = builtIns).shouldBeEmpty()
  }

  test("loads a valid command file") {
    val dir = Files.createTempDirectory("k-cmd")
    dir
      .resolve("review.md")
      .writeText(
        """
        ---
        description: Review changes
        agent: code-reviewer
        ---
        Please review the recent changes.
        """
          .trimIndent()
      )

    val cmds = loadCommandSpecs(dir, knownAgentIds = setOf("code-reviewer"), reservedNames = builtIns)

    cmds shouldHaveSize 1
    cmds[0].name shouldBe "review"
    cmds[0].description shouldBe "Review changes"
    cmds[0].agentId shouldBe "code-reviewer"
    cmds[0].promptBody shouldBe "Please review the recent changes."
  }

  test("description is optional") {
    val dir = Files.createTempDirectory("k-cmd")
    dir.resolve("foo.md").writeText("---\nagent: a\n---\nbody")

    val cmds = loadCommandSpecs(dir, knownAgentIds = setOf("a"), reservedNames = builtIns)

    cmds[0].description shouldBe null
  }

  test("commands are sorted by name") {
    val dir = Files.createTempDirectory("k-cmd")
    dir.resolve("zebra.md").writeText("---\nagent: a\n---\nbody")
    dir.resolve("alpha.md").writeText("---\nagent: a\n---\nbody")

    val cmds = loadCommandSpecs(dir, knownAgentIds = setOf("a"), reservedNames = builtIns)

    cmds.map { it.name } shouldBe listOf("alpha", "zebra")
  }

  test("throws Malformed for file without frontmatter") {
    val dir = Files.createTempDirectory("k-cmd")
    dir.resolve("no-front.md").writeText("just body, no frontmatter")

    val ex =
      shouldThrow<CommandLoadException> { loadCommandSpecs(dir, knownAgentIds = setOf("a"), reservedNames = builtIns) }

    ex.errors shouldHaveSize 1
    ex.errors[0] shouldBe instanceOf<CommandLoadError.Malformed>()
    ex.errors[0].commandName shouldBe "no-front"
  }

  test("throws Malformed for unparseable YAML") {
    val dir = Files.createTempDirectory("k-cmd")
    dir.resolve("bad.md").writeText("---\nagent: [unclosed\n---\nbody")

    val ex =
      shouldThrow<CommandLoadException> { loadCommandSpecs(dir, knownAgentIds = setOf("a"), reservedNames = builtIns) }

    ex.errors[0] shouldBe instanceOf<CommandLoadError.Malformed>()
  }

  test("throws MissingAgent when 'agent' key is absent") {
    val dir = Files.createTempDirectory("k-cmd")
    dir.resolve("no-agent.md").writeText("---\ndescription: hi\n---\nbody")

    val ex =
      shouldThrow<CommandLoadException> { loadCommandSpecs(dir, knownAgentIds = setOf("a"), reservedNames = builtIns) }

    ex.errors[0] shouldBe instanceOf<CommandLoadError.MissingAgent>()
  }

  test("throws UnknownAgent when 'agent' references a missing agent") {
    val dir = Files.createTempDirectory("k-cmd")
    dir.resolve("bad-agent.md").writeText("---\nagent: ghost\n---\nbody")

    val ex =
      shouldThrow<CommandLoadException> { loadCommandSpecs(dir, knownAgentIds = setOf("a"), reservedNames = builtIns) }

    val unknown = ex.errors[0] as CommandLoadError.UnknownAgent
    unknown.agentId shouldBe "ghost"
  }

  test("throws DuplicateName when file name collides with a built-in") {
    val dir = Files.createTempDirectory("k-cmd")
    dir.resolve("init.md").writeText("---\nagent: a\n---\nbody")

    val ex =
      shouldThrow<CommandLoadException> { loadCommandSpecs(dir, knownAgentIds = setOf("a"), reservedNames = builtIns) }

    ex.errors[0] shouldBe instanceOf<CommandLoadError.DuplicateName>()
    ex.errors[0].commandName shouldBe "init"
  }

  test("aggregates multiple errors across files") {
    val dir = Files.createTempDirectory("k-cmd")
    dir.resolve("bad1.md").writeText("not yaml")
    dir.resolve("bad2.md").writeText("---\nagent: ghost\n---\nbody")

    val ex =
      shouldThrow<CommandLoadException> { loadCommandSpecs(dir, knownAgentIds = setOf("a"), reservedNames = builtIns) }

    ex.errors shouldHaveSize 2
  }

  test("exception message lists every error") {
    val dir = Files.createTempDirectory("k-cmd")
    dir.resolve("a.md").writeText("---\nagent: ghost\n---\nbody")
    dir.resolve("b.md").writeText("not yaml")

    val ex =
      shouldThrow<CommandLoadException> {
        loadCommandSpecs(dir, knownAgentIds = setOf("known"), reservedNames = builtIns)
      }

    ex.message!! shouldContain "ghost"
    ex.message!! shouldContain "b"
  }

  test("trims trailing whitespace from promptBody") {
    val dir = Files.createTempDirectory("k-cmd")
    dir.resolve("c.md").writeText("---\nagent: a\n---\nbody text\n\n\n")

    val cmds = loadCommandSpecs(dir, knownAgentIds = setOf("a"), reservedNames = builtIns)

    cmds[0].promptBody shouldBe "body text"
  }

  test("throws ReadFailed when a command file is not readable") {
    val dir = Files.createTempDirectory("k-cmd-unreadable")
    val file = dir.resolve("locked.md").also { it.writeText("---\nagent: a\n---\nbody") }
    file.toFile().setReadable(false)

    try {
      if (!file.toFile().canRead()) {
        val ex =
          shouldThrow<CommandLoadException> {
            loadCommandSpecs(dir, knownAgentIds = setOf("a"), reservedNames = builtIns)
          }

        ex.errors shouldHaveSize 1
        ex.errors[0] shouldBe instanceOf<CommandLoadError.ReadFailed>()
        ex.errors[0].commandName shouldBe "locked"
      }
    } finally {
      file.toFile().setReadable(true)
    }
  }

  test("empty-string description is treated as absent") {
    val dir = Files.createTempDirectory("k-cmd")
    dir.resolve("empty-desc.md").writeText("---\nagent: a\ndescription: \"\"\n---\nbody")

    val cmds = loadCommandSpecs(dir, knownAgentIds = setOf("a"), reservedNames = builtIns)

    cmds shouldHaveSize 1
    cmds[0].description shouldBe null
  }

  test("agent with YAML null value throws a load error") {
    val dir = Files.createTempDirectory("k-cmd")
    dir.resolve("null-agent.md").writeText("---\nagent: ~\n---\nbody")

    val ex =
      shouldThrow<CommandLoadException> { loadCommandSpecs(dir, knownAgentIds = setOf("a"), reservedNames = builtIns) }

    ex.errors shouldHaveSize 1
    ex.errors[0].commandName shouldBe "null-agent"
  }
}
