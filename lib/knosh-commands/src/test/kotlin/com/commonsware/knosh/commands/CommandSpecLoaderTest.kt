package com.commonsware.knosh.commands

import de.infix.testBalloon.framework.core.testSuite
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.types.instanceOf
import java.nio.file.Files
import okio.FileSystem
import okio.Path.Companion.toPath
import okio.fakefilesystem.FakeFileSystem

val CommandSpecLoaderTest by testSuite {
  val builtIns = setOf("init", "kdocs", "list-agents", "list-tools", "prompt")

  test("returns empty list when commands dir does not exist") {
    val fs = FakeFileSystem()

    loadCommandSpecs("/missing/cmds".toPath(), knownAgentIds = setOf("a"), reservedNames = builtIns, fileSystem = fs)
      .shouldBeEmpty()
  }

  test("returns empty list when dir has no .md files") {
    val fs = FakeFileSystem()
    val dir = "/test/cmds".toPath()
    fs.createDirectories(dir)
    fs.write(dir / "README.txt") { writeUtf8("not a command") }

    loadCommandSpecs(dir, knownAgentIds = setOf("a"), reservedNames = builtIns, fileSystem = fs).shouldBeEmpty()
  }

  test("loads a valid command file") {
    val fs = FakeFileSystem()
    val dir = "/test/cmds".toPath()
    fs.createDirectories(dir)
    fs.write(dir / "review.md") {
      writeUtf8(
        """
        ---
        description: Review changes
        agent: code-reviewer
        ---
        Please review the recent changes.
        """
          .trimIndent()
      )
    }

    val cmds = loadCommandSpecs(dir, knownAgentIds = setOf("code-reviewer"), reservedNames = builtIns, fileSystem = fs)

    cmds shouldHaveSize 1
    cmds[0].name shouldBe "review"
    cmds[0].description shouldBe "Review changes"
    cmds[0].agentId shouldBe "code-reviewer"
    cmds[0].promptBody shouldBe "Please review the recent changes."
  }

  test("description is optional") {
    val fs = FakeFileSystem()
    val dir = "/test/cmds".toPath()
    fs.createDirectories(dir)
    fs.write(dir / "foo.md") { writeUtf8("---\nagent: a\n---\nbody") }

    val cmds = loadCommandSpecs(dir, knownAgentIds = setOf("a"), reservedNames = builtIns, fileSystem = fs)

    cmds[0].description shouldBe null
  }

  test("commands are sorted by name") {
    val fs = FakeFileSystem()
    val dir = "/test/cmds".toPath()
    fs.createDirectories(dir)
    fs.write(dir / "zebra.md") { writeUtf8("---\nagent: a\n---\nbody") }
    fs.write(dir / "alpha.md") { writeUtf8("---\nagent: a\n---\nbody") }

    val cmds = loadCommandSpecs(dir, knownAgentIds = setOf("a"), reservedNames = builtIns, fileSystem = fs)

    cmds.map { it.name } shouldBe listOf("alpha", "zebra")
  }

  test("throws Malformed for file without frontmatter") {
    val fs = FakeFileSystem()
    val dir = "/test/cmds".toPath()
    fs.createDirectories(dir)
    fs.write(dir / "no-front.md") { writeUtf8("just body, no frontmatter") }

    val ex =
      shouldThrow<CommandLoadException> {
        loadCommandSpecs(dir, knownAgentIds = setOf("a"), reservedNames = builtIns, fileSystem = fs)
      }

    ex.errors shouldHaveSize 1
    ex.errors[0] shouldBe instanceOf<CommandLoadError.Malformed>()
    ex.errors[0].commandName shouldBe "no-front"
  }

  test("throws Malformed for unparseable YAML") {
    val fs = FakeFileSystem()
    val dir = "/test/cmds".toPath()
    fs.createDirectories(dir)
    fs.write(dir / "bad.md") { writeUtf8("---\nagent: [unclosed\n---\nbody") }

    val ex =
      shouldThrow<CommandLoadException> {
        loadCommandSpecs(dir, knownAgentIds = setOf("a"), reservedNames = builtIns, fileSystem = fs)
      }

    ex.errors[0] shouldBe instanceOf<CommandLoadError.Malformed>()
  }

  test("throws MissingAgent when 'agent' key is absent") {
    val fs = FakeFileSystem()
    val dir = "/test/cmds".toPath()
    fs.createDirectories(dir)
    fs.write(dir / "no-agent.md") { writeUtf8("---\ndescription: hi\n---\nbody") }

    val ex =
      shouldThrow<CommandLoadException> {
        loadCommandSpecs(dir, knownAgentIds = setOf("a"), reservedNames = builtIns, fileSystem = fs)
      }

    ex.errors[0] shouldBe instanceOf<CommandLoadError.MissingAgent>()
  }

  test("throws UnknownAgent when 'agent' references a missing agent") {
    val fs = FakeFileSystem()
    val dir = "/test/cmds".toPath()
    fs.createDirectories(dir)
    fs.write(dir / "bad-agent.md") { writeUtf8("---\nagent: ghost\n---\nbody") }

    val ex =
      shouldThrow<CommandLoadException> {
        loadCommandSpecs(dir, knownAgentIds = setOf("a"), reservedNames = builtIns, fileSystem = fs)
      }

    val unknown = ex.errors[0] as CommandLoadError.UnknownAgent
    unknown.agentId shouldBe "ghost"
  }

  test("throws DuplicateName when file name collides with a built-in") {
    val fs = FakeFileSystem()
    val dir = "/test/cmds".toPath()
    fs.createDirectories(dir)
    fs.write(dir / "init.md") { writeUtf8("---\nagent: a\n---\nbody") }

    val ex =
      shouldThrow<CommandLoadException> {
        loadCommandSpecs(dir, knownAgentIds = setOf("a"), reservedNames = builtIns, fileSystem = fs)
      }

    ex.errors[0] shouldBe instanceOf<CommandLoadError.DuplicateName>()
    ex.errors[0].commandName shouldBe "init"
  }

  test("aggregates multiple errors across files") {
    val fs = FakeFileSystem()
    val dir = "/test/cmds".toPath()
    fs.createDirectories(dir)
    fs.write(dir / "bad1.md") { writeUtf8("not yaml") }
    fs.write(dir / "bad2.md") { writeUtf8("---\nagent: ghost\n---\nbody") }

    val ex =
      shouldThrow<CommandLoadException> {
        loadCommandSpecs(dir, knownAgentIds = setOf("a"), reservedNames = builtIns, fileSystem = fs)
      }

    ex.errors shouldHaveSize 2
  }

  test("exception message lists every error") {
    val fs = FakeFileSystem()
    val dir = "/test/cmds".toPath()
    fs.createDirectories(dir)
    fs.write(dir / "a.md") { writeUtf8("---\nagent: ghost\n---\nbody") }
    fs.write(dir / "b.md") { writeUtf8("not yaml") }

    val ex =
      shouldThrow<CommandLoadException> {
        loadCommandSpecs(dir, knownAgentIds = setOf("known"), reservedNames = builtIns, fileSystem = fs)
      }

    ex.message!! shouldContain "ghost"
    ex.message!! shouldContain "b"
  }

  test("trims trailing whitespace from promptBody") {
    val fs = FakeFileSystem()
    val dir = "/test/cmds".toPath()
    fs.createDirectories(dir)
    fs.write(dir / "c.md") { writeUtf8("---\nagent: a\n---\nbody text\n\n\n") }

    val cmds = loadCommandSpecs(dir, knownAgentIds = setOf("a"), reservedNames = builtIns, fileSystem = fs)

    cmds[0].promptBody shouldBe "body text"
  }

  test("throws ReadFailed when a command file is not readable") {
    val dir = Files.createTempDirectory("k-cmd-unreadable")
    val file = dir.resolve("locked.md").also { it.toFile().writeText("---\nagent: a\n---\nbody") }
    file.toFile().setReadable(false)

    try {
      if (!file.toFile().canRead()) {
        val ex =
          shouldThrow<CommandLoadException> {
            loadCommandSpecs(
              dir.toString().toPath(),
              knownAgentIds = setOf("a"),
              reservedNames = builtIns,
              fileSystem = FileSystem.SYSTEM,
            )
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
    val fs = FakeFileSystem()
    val dir = "/test/cmds".toPath()
    fs.createDirectories(dir)
    fs.write(dir / "empty-desc.md") { writeUtf8("---\nagent: a\ndescription: \"\"\n---\nbody") }

    val cmds = loadCommandSpecs(dir, knownAgentIds = setOf("a"), reservedNames = builtIns, fileSystem = fs)

    cmds shouldHaveSize 1
    cmds[0].description shouldBe null
  }

  test("default fileSystem parameter accepts call without explicit arg") {
    loadCommandSpecs(
        "/nonexistent/knosh/commands/path".toPath(),
        knownAgentIds = emptySet(),
        reservedNames = emptySet(),
      )
      .shouldBeEmpty()
  }

  test("agent with YAML null value throws a load error") {
    val fs = FakeFileSystem()
    val dir = "/test/cmds".toPath()
    fs.createDirectories(dir)
    fs.write(dir / "null-agent.md") { writeUtf8("---\nagent: ~\n---\nbody") }

    val ex =
      shouldThrow<CommandLoadException> {
        loadCommandSpecs(dir, knownAgentIds = setOf("a"), reservedNames = builtIns, fileSystem = fs)
      }

    ex.errors shouldHaveSize 1
    ex.errors[0].commandName shouldBe "null-agent"
  }
}
