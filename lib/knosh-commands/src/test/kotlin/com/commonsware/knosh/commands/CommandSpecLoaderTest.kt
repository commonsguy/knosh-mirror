package com.commonsware.knosh.commands

import com.commonsware.knosh.common.ToolPermission
import de.infix.testBalloon.framework.core.testSuite
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.maps.shouldBeEmpty
import io.kotest.matchers.maps.shouldContainKey
import io.kotest.matchers.maps.shouldNotContainKey
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.types.instanceOf
import io.kotest.matchers.types.shouldBeInstanceOf
import java.io.IOException
import java.nio.file.Files
import okio.FileSystem
import okio.ForwardingFileSystem
import okio.Path
import okio.Path.Companion.toPath
import okio.Source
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
    cmds[0].options shouldBe emptyList()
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

  test("whitespace-only description is treated as absent") {
    val fs = FakeFileSystem()
    val commandsDir = "/cmds".toPath()
    fs.createDirectories(commandsDir)
    fs.write(commandsDir / "review.md") {
      writeUtf8(
        """
        ---
        agent: code-reviewer
        description: "   "
        ---

        Body.
        """
          .trimIndent()
      )
    }

    val cmds =
      loadCommandSpecs(commandsDir, knownAgentIds = setOf("code-reviewer"), reservedNames = emptySet(), fileSystem = fs)

    cmds.single().description shouldBe null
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

  test("loads a command with description and options both present") {
    val fs = FakeFileSystem()
    val dir = "/test/cmds".toPath()
    fs.createDirectories(dir)
    fs.write(dir / "full.md") {
      writeUtf8(
        """
        ---
        agent: a
        description: Full command
        options:
          - name: tag
            help: A tag value
            type: string
            required: true
            multiple: true
        ---
        body
        """
          .trimIndent()
      )
    }

    val cmds = loadCommandSpecs(dir, knownAgentIds = setOf("a"), reservedNames = builtIns, fileSystem = fs)

    cmds[0].description shouldBe "Full command"
    cmds[0].options shouldHaveSize 1
    cmds[0].options[0].name shouldBe "tag"
    cmds[0].options[0].help shouldBe "A tag value"
    cmds[0].options[0].required shouldBe true
    cmds[0].options[0].multiple shouldBe true
  }

  test("loads a choice option with help, required, multiple, and choices all set") {
    val fs = FakeFileSystem()
    val dir = "/test/cmds".toPath()
    fs.createDirectories(dir)
    fs.write(dir / "all-fields.md") {
      writeUtf8(
        """
        ---
        agent: a
        options:
          - name: color
            help: Pick a color
            type: choice
            required: true
            multiple: true
            choices: [red, green, blue]
        ---
        body
        """
          .trimIndent()
      )
    }

    val cmds = loadCommandSpecs(dir, knownAgentIds = setOf("a"), reservedNames = builtIns, fileSystem = fs)

    cmds[0].options[0].help shouldBe "Pick a color"
    cmds[0].options[0].type shouldBe OptionType.ChoiceType(listOf("red", "green", "blue"))
    cmds[0].options[0].required shouldBe true
    cmds[0].options[0].multiple shouldBe true
  }

  test("command without options key has empty options list") {
    val fs = FakeFileSystem()
    val dir = "/test/cmds".toPath()
    fs.createDirectories(dir)
    fs.write(dir / "simple.md") { writeUtf8("---\nagent: a\n---\nbody") }

    val cmds = loadCommandSpecs(dir, knownAgentIds = setOf("a"), reservedNames = builtIns, fileSystem = fs)

    cmds[0].options shouldBe emptyList()
  }

  test("loads a command with a string option") {
    val fs = FakeFileSystem()
    val dir = "/test/cmds".toPath()
    fs.createDirectories(dir)
    fs.write(dir / "cmd.md") {
      writeUtf8(
        """
        ---
        agent: a
        options:
          - name: format
            help: Output format
            type: string
        ---
        body
        """
          .trimIndent()
      )
    }

    val cmds = loadCommandSpecs(dir, knownAgentIds = setOf("a"), reservedNames = builtIns, fileSystem = fs)

    cmds[0].options shouldHaveSize 1
    cmds[0].options[0].name shouldBe "format"
    cmds[0].options[0].help shouldBe "Output format"
    cmds[0].options[0].type shouldBe OptionType.StringType
    cmds[0].options[0].required shouldBe false
    cmds[0].options[0].multiple shouldBe false
  }

  test("loads int, float, boolean, and file option types") {
    val fs = FakeFileSystem()
    val dir = "/test/cmds".toPath()
    fs.createDirectories(dir)
    fs.write(dir / "multi.md") {
      writeUtf8(
        """
        ---
        agent: a
        options:
          - name: count
            type: int
          - name: ratio
            type: float
          - name: verbose
            type: boolean
          - name: output
            type: file
        ---
        body
        """
          .trimIndent()
      )
    }

    val cmds = loadCommandSpecs(dir, knownAgentIds = setOf("a"), reservedNames = builtIns, fileSystem = fs)

    cmds[0].options shouldHaveSize 4
    cmds[0].options[0].type shouldBe OptionType.IntType
    cmds[0].options[1].type shouldBe OptionType.FloatType
    cmds[0].options[2].type shouldBe OptionType.BooleanFlagType
    cmds[0].options[3].type shouldBe OptionType.FileType
  }

  test("loads a choice option with its choices list") {
    val fs = FakeFileSystem()
    val dir = "/test/cmds".toPath()
    fs.createDirectories(dir)
    fs.write(dir / "choose.md") {
      writeUtf8(
        """
        ---
        agent: a
        options:
          - name: color
            type: choice
            choices: [red, green, blue]
        ---
        body
        """
          .trimIndent()
      )
    }

    val cmds = loadCommandSpecs(dir, knownAgentIds = setOf("a"), reservedNames = builtIns, fileSystem = fs)

    cmds[0].options[0].type shouldBe OptionType.ChoiceType(listOf("red", "green", "blue"))
  }

  test("loads required and multiple flags") {
    val fs = FakeFileSystem()
    val dir = "/test/cmds".toPath()
    fs.createDirectories(dir)
    fs.write(dir / "flags.md") {
      writeUtf8(
        """
        ---
        agent: a
        options:
          - name: tag
            type: string
            required: true
            multiple: true
        ---
        body
        """
          .trimIndent()
      )
    }

    val cmds = loadCommandSpecs(dir, knownAgentIds = setOf("a"), reservedNames = builtIns, fileSystem = fs)

    cmds[0].options[0].required shouldBe true
    cmds[0].options[0].multiple shouldBe true
  }

  test("option help defaults to null when absent") {
    val fs = FakeFileSystem()
    val dir = "/test/cmds".toPath()
    fs.createDirectories(dir)
    fs.write(dir / "nohelp.md") { writeUtf8("---\nagent: a\noptions:\n  - name: flag\n    type: boolean\n---\nbody") }

    val cmds = loadCommandSpecs(dir, knownAgentIds = setOf("a"), reservedNames = builtIns, fileSystem = fs)

    cmds[0].options[0].help shouldBe null
  }

  test("throws Malformed for unknown option type") {
    val fs = FakeFileSystem()
    val dir = "/test/cmds".toPath()
    fs.createDirectories(dir)
    fs.write(dir / "bad-type.md") { writeUtf8("---\nagent: a\noptions:\n  - name: foo\n    type: uuid\n---\nbody") }

    val ex =
      shouldThrow<CommandLoadException> {
        loadCommandSpecs(dir, knownAgentIds = setOf("a"), reservedNames = builtIns, fileSystem = fs)
      }

    ex.errors[0] shouldBe instanceOf<CommandLoadError.Malformed>()
    ex.errors[0].message shouldContain "unknown type"
  }

  test("throws Malformed for choice option without choices list") {
    val fs = FakeFileSystem()
    val dir = "/test/cmds".toPath()
    fs.createDirectories(dir)
    fs.write(dir / "no-choices.md") {
      writeUtf8("---\nagent: a\noptions:\n  - name: color\n    type: choice\n---\nbody")
    }

    val ex =
      shouldThrow<CommandLoadException> {
        loadCommandSpecs(dir, knownAgentIds = setOf("a"), reservedNames = builtIns, fileSystem = fs)
      }

    ex.errors[0] shouldBe instanceOf<CommandLoadError.Malformed>()
    ex.errors[0].message shouldContain "choices"
  }

  test("whitespace-only agent is treated as missing") {
    val fs = FakeFileSystem()
    val dir = "/test/cmds".toPath()
    fs.createDirectories(dir)
    fs.write(dir / "ws-agent.md") { writeUtf8("---\nagent: \"   \"\n---\nbody") }

    val ex =
      shouldThrow<CommandLoadException> {
        loadCommandSpecs(dir, knownAgentIds = setOf("a"), reservedNames = builtIns, fileSystem = fs)
      }

    ex.errors[0] shouldBe instanceOf<CommandLoadError.MissingAgent>()
  }

  test("ReadFailed uses class name when IOException has null message") {
    val delegate = FakeFileSystem()
    val dir = "/test/cmds".toPath()
    delegate.createDirectories(dir)
    delegate.write(dir / "cmd.md") { writeUtf8("---\nagent: a\n---\nbody") }

    val throwingFs =
      object : ForwardingFileSystem(delegate) {
        override fun source(file: Path): Source = throw IOException()
      }

    val ex =
      shouldThrow<CommandLoadException> {
        loadCommandSpecs(dir, knownAgentIds = setOf("a"), reservedNames = builtIns, fileSystem = throwingFs)
      }

    val error = ex.errors[0] as CommandLoadError.ReadFailed
    error.message shouldContain "IOException"
  }

  test("throws Malformed for choice option with empty choices list") {
    val fs = FakeFileSystem()
    val dir = "/test/cmds".toPath()
    fs.createDirectories(dir)
    fs.write(dir / "empty-choices.md") {
      writeUtf8("---\nagent: a\noptions:\n  - name: color\n    type: choice\n    choices: []\n---\nbody")
    }

    val ex =
      shouldThrow<CommandLoadException> {
        loadCommandSpecs(dir, knownAgentIds = setOf("a"), reservedNames = builtIns, fileSystem = fs)
      }

    ex.errors[0] shouldBe instanceOf<CommandLoadError.Malformed>()
  }

  test("option named __extra is rejected as reserved") {
    val fs = FakeFileSystem()
    val dir = "/cmds".toPath()
    fs.createDirectories(dir)
    fs.write(dir / "cmd.md") {
      writeUtf8(
        """
        ---
        agent: code-reviewer
        options:
          - name: __extra
            type: string
        ---
        body
        """
          .trimIndent()
      )
    }

    val ex =
      shouldThrow<CommandLoadException> {
        loadCommandSpecs(dir, knownAgentIds = setOf("code-reviewer"), reservedNames = emptySet(), fileSystem = fs)
      }

    ex.errors.single() shouldBe instanceOf<CommandLoadError.Malformed>()
    ex.errors.single().message shouldContain "__extra"
  }

  test("trailingArgsName is loaded from frontmatter") {
    val fs = FakeFileSystem()
    val dir = "/cmds".toPath()
    fs.createDirectories(dir)
    fs.write(dir / "cmd.md") {
      writeUtf8(
        """
        ---
        agent: a
        trailingArgsName: files
        ---
        body
        """
          .trimIndent()
      )
    }

    val cmds = loadCommandSpecs(dir, knownAgentIds = setOf("a"), reservedNames = emptySet(), fileSystem = fs)

    cmds.single().trailingArgsName shouldBe "files"
  }

  test("trailingArgsName defaults to null when absent") {
    val fs = FakeFileSystem()
    val dir = "/cmds".toPath()
    fs.createDirectories(dir)
    fs.write(dir / "cmd.md") { writeUtf8("---\nagent: a\n---\nbody") }

    val cmds = loadCommandSpecs(dir, knownAgentIds = setOf("a"), reservedNames = emptySet(), fileSystem = fs)

    cmds.single().trailingArgsName shouldBe null
  }

  test("trailingArgsName that conflicts with a declared option name is a load error") {
    val fs = FakeFileSystem()
    val dir = "/cmds".toPath()
    fs.createDirectories(dir)
    fs.write(dir / "cmd.md") {
      writeUtf8(
        """
        ---
        agent: a
        trailingArgsName: tag
        options:
          - name: tag
            type: string
        ---
        body
        """
          .trimIndent()
      )
    }

    val ex =
      shouldThrow<CommandLoadException> {
        loadCommandSpecs(dir, knownAgentIds = setOf("a"), reservedNames = emptySet(), fileSystem = fs)
      }

    ex.errors.single() shouldBe instanceOf<CommandLoadError.Malformed>()
    ex.errors.single().message shouldContain "trailingArgsName"
  }

  test("whitespace-only trailingArgsName is treated as absent") {
    val fs = FakeFileSystem()
    val dir = "/cmds".toPath()
    fs.createDirectories(dir)
    fs.write(dir / "cmd.md") { writeUtf8("---\nagent: a\ntrailingArgsName: \"   \"\n---\nbody") }

    val cmds = loadCommandSpecs(dir, knownAgentIds = setOf("a"), reservedNames = emptySet(), fileSystem = fs)

    cmds.single().trailingArgsName shouldBe null
  }

  test("outputFile matching a multiple option name is valid") {
    val fs = FakeFileSystem()
    val dir = "/cmds".toPath()
    fs.createDirectories(dir)
    fs.write(dir / "cmd.md") {
      writeUtf8(
        """
        ---
        agent: a
        outputFile: src
        options:
          - name: src
            type: file
            multiple: true
        ---
        body
        """
          .trimIndent()
      )
    }

    val cmds = loadCommandSpecs(dir, knownAgentIds = setOf("a"), reservedNames = emptySet(), fileSystem = fs)

    cmds.single().outputFile shouldBe "src"
  }

  test("outputFile that is a Mustache template is valid") {
    val fs = FakeFileSystem()
    val dir = "/cmds".toPath()
    fs.createDirectories(dir)
    fs.write(dir / "cmd.md") {
      writeUtf8(
        """
        ---
        agent: a
        outputFile: "{{ name }}.txt"
        options:
          - name: name
            type: string
        ---
        body
        """
          .trimIndent()
      )
    }

    val cmds = loadCommandSpecs(dir, knownAgentIds = setOf("a"), reservedNames = emptySet(), fileSystem = fs)

    cmds.single().outputFile shouldBe "{{ name }}.txt"
  }

  test("outputFile defaults to null when absent") {
    val fs = FakeFileSystem()
    val dir = "/cmds".toPath()
    fs.createDirectories(dir)
    fs.write(dir / "cmd.md") { writeUtf8("---\nagent: a\n---\nbody") }

    val cmds = loadCommandSpecs(dir, knownAgentIds = setOf("a"), reservedNames = emptySet(), fileSystem = fs)

    cmds.single().outputFile shouldBe null
  }

  test("outputFile that is neither a multiple option name nor a Mustache template is a load error") {
    val fs = FakeFileSystem()
    val dir = "/cmds".toPath()
    fs.createDirectories(dir)
    fs.write(dir / "cmd.md") {
      writeUtf8(
        """
        ---
        agent: a
        outputFile: out.txt
        options:
          - name: src
            type: file
            multiple: true
        ---
        body
        """
          .trimIndent()
      )
    }

    val ex =
      shouldThrow<CommandLoadException> {
        loadCommandSpecs(dir, knownAgentIds = setOf("a"), reservedNames = emptySet(), fileSystem = fs)
      }

    ex.errors.single() shouldBe instanceOf<CommandLoadError.Malformed>()
    ex.errors.single().message shouldContain "outputFile"
  }

  test("outputFile that names a non-multiple option is a load error") {
    val fs = FakeFileSystem()
    val dir = "/cmds".toPath()
    fs.createDirectories(dir)
    fs.write(dir / "cmd.md") {
      writeUtf8(
        """
        ---
        agent: a
        outputFile: src
        options:
          - name: src
            type: file
        ---
        body
        """
          .trimIndent()
      )
    }

    val ex =
      shouldThrow<CommandLoadException> {
        loadCommandSpecs(dir, knownAgentIds = setOf("a"), reservedNames = emptySet(), fileSystem = fs)
      }

    ex.errors.single() shouldBe instanceOf<CommandLoadError.Malformed>()
    ex.errors.single().message shouldContain "outputFile"
  }

  test("whitespace-only outputFile is treated as absent") {
    val fs = FakeFileSystem()
    val dir = "/cmds".toPath()
    fs.createDirectories(dir)
    fs.write(dir / "cmd.md") { writeUtf8("---\nagent: a\noutputFile: \"   \"\n---\nbody") }

    val cmds = loadCommandSpecs(dir, knownAgentIds = setOf("a"), reservedNames = emptySet(), fileSystem = fs)

    cmds.single().outputFile shouldBe null
  }

  // ── permission: parsing ──────────────────────────────────────────────────────

  test("command with permission block loads tool permissions") {
    val fs = FakeFileSystem()
    val dir = "/cmd".toPath()
    fs.createDirectories(dir)
    fs.write(dir / "cmd.md") {
      writeUtf8(
        """
        ---
        agent: a
        permission:
          text-write: deny
          glob: allow
        ---
        """
          .trimIndent()
      )
    }

    val cmds =
      loadCommandSpecs(
        dir,
        knownAgentIds = setOf("a"),
        reservedNames = emptySet(),
        knownToolNames = setOf("text-write", "glob"),
        fileSystem = fs,
      )

    cmds.single().permissions["text-write"] shouldBe listOf(ToolPermission("*", isAllowed = false))
    cmds.single().permissions["glob"] shouldBe listOf(ToolPermission("*", isAllowed = true))
  }

  test("command with external_directory permission loads externalDirectories") {
    val fs = FakeFileSystem()
    val dir = "/cmd".toPath()
    val home = System.getProperty("user.home")
    fs.createDirectories(dir)
    fs.write(dir / "cmd.md") {
      writeUtf8(
        """
        ---
        agent: a
        permission:
          external_directory:
            "~/projects/**": allow
            "*": deny
        ---
        """
          .trimIndent()
      )
    }

    val cmds =
      loadCommandSpecs(
        dir,
        knownAgentIds = setOf("a"),
        reservedNames = emptySet(),
        knownToolNames = null,
        fileSystem = fs,
      )

    cmds.single().externalDirectories["$home/projects/**"] shouldBe true
    cmds.single().externalDirectories["*"] shouldBe false
  }

  test("command without permission block has empty permissions and externalDirectories") {
    val fs = FakeFileSystem()
    val dir = "/cmd".toPath()
    fs.createDirectories(dir)
    fs.write(dir / "cmd.md") { writeUtf8("---\nagent: a\n---\n") }

    val cmds = loadCommandSpecs(dir, knownAgentIds = setOf("a"), reservedNames = emptySet(), fileSystem = fs)

    cmds.single().permissions.shouldBeEmpty()
    cmds.single().externalDirectories.shouldBeEmpty()
  }

  test("unknown tool names in permission block filtered by knownToolNames") {
    val fs = FakeFileSystem()
    val dir = "/cmd".toPath()
    fs.createDirectories(dir)
    fs.write(dir / "cmd.md") {
      writeUtf8(
        """
        ---
        agent: a
        permission:
          text-write: deny
          bash: allow
        ---
        """
          .trimIndent()
      )
    }

    val cmds =
      loadCommandSpecs(
        dir,
        knownAgentIds = setOf("a"),
        reservedNames = emptySet(),
        knownToolNames = setOf("text-write"),
        fileSystem = fs,
      )

    cmds.single().permissions shouldContainKey "text-write"
    cmds.single().permissions shouldNotContainKey "bash"
  }

  test("command with invalid permission value produces CommandLoadError.Malformed") {
    val fs = FakeFileSystem()
    val dir = "/cmd".toPath()
    fs.createDirectories(dir)
    fs.write(dir / "cmd.md") {
      writeUtf8(
        """
        ---
        agent: a
        permission:
          glob: maybe
        ---
        """
          .trimIndent()
      )
    }

    val ex =
      shouldThrow<CommandLoadException> {
        loadCommandSpecs(
          dir,
          knownAgentIds = setOf("a"),
          reservedNames = emptySet(),
          knownToolNames = null,
          fileSystem = fs,
        )
      }

    ex.errors.single().shouldBeInstanceOf<CommandLoadError.Malformed>()
    (ex.errors.single() as CommandLoadError.Malformed).message shouldContain "maybe"
  }

  test("command with ask permission value produces CommandLoadError.Malformed mentioning ask") {
    val fs = FakeFileSystem()
    val dir = "/cmd".toPath()
    fs.createDirectories(dir)
    fs.write(dir / "cmd.md") {
      writeUtf8(
        """
        ---
        agent: a
        permission:
          glob: ask
        ---
        """
          .trimIndent()
      )
    }

    val ex =
      shouldThrow<CommandLoadException> {
        loadCommandSpecs(
          dir,
          knownAgentIds = setOf("a"),
          reservedNames = emptySet(),
          knownToolNames = null,
          fileSystem = fs,
        )
      }

    (ex.errors.single() as CommandLoadError.Malformed).message shouldContain "ask"
  }

  // ── temperature frontmatter ─────────────────────────────────────────────────

  test("loads command with valid temperature frontmatter") {
    val fs = FakeFileSystem()
    val dir = "/cmds".toPath()
    fs.createDirectories(dir)
    fs.write(dir / "warm.md") {
      writeUtf8(
        """
        ---
        agent: test-agent
        temperature: 0.4
        ---
        Body.
        """
          .trimIndent()
      )
    }

    val specs = loadCommandSpecs(dir, setOf("test-agent"), emptySet(), fileSystem = fs)

    specs.single().temperature shouldBe 0.4
  }

  test("temperature defaults to null when absent") {
    val fs = FakeFileSystem()
    val dir = "/cmds".toPath()
    fs.createDirectories(dir)
    fs.write(dir / "plain.md") { writeUtf8("---\nagent: test-agent\n---\nBody.") }

    val spec = loadCommandSpecs(dir, setOf("test-agent"), emptySet(), fileSystem = fs).single()

    spec.temperature shouldBe null
  }

  test("rejects temperature below 0.0") {
    val fs = FakeFileSystem()
    val dir = "/cmds".toPath()
    fs.createDirectories(dir)
    fs.write(dir / "bad-temp.md") { writeUtf8("---\nagent: test-agent\ntemperature: -0.1\n---\nBody.") }

    val ex =
      shouldThrow<CommandLoadException> { loadCommandSpecs(dir, setOf("test-agent"), emptySet(), fileSystem = fs) }

    (ex.errors.single() as CommandLoadError.Malformed).message shouldContain "temperature"
  }

  test("rejects temperature above 2.0") {
    val fs = FakeFileSystem()
    val dir = "/cmds".toPath()
    fs.createDirectories(dir)
    fs.write(dir / "hot-temp.md") { writeUtf8("---\nagent: test-agent\ntemperature: 2.5\n---\nBody.") }

    val ex =
      shouldThrow<CommandLoadException> { loadCommandSpecs(dir, setOf("test-agent"), emptySet(), fileSystem = fs) }

    (ex.errors.single() as CommandLoadError.Malformed).message shouldContain "temperature"
  }

  test("accepts temperature boundary values 0.0 and 2.0") {
    val fs = FakeFileSystem()
    val dir = "/cmds".toPath()
    fs.createDirectories(dir)
    fs.write(dir / "low.md") { writeUtf8("---\nagent: a\ntemperature: 0.0\n---\nbody") }
    fs.write(dir / "high.md") { writeUtf8("---\nagent: a\ntemperature: 2.0\n---\nbody") }

    val specs = loadCommandSpecs(dir, setOf("a"), emptySet(), fileSystem = fs)

    specs.first { it.name == "low" }.temperature shouldBe 0.0
    specs.first { it.name == "high" }.temperature shouldBe 2.0
  }

  // ── parallel frontmatter ────────────────────────────────────────────────────

  test("loads command with valid parallel frontmatter") {
    val fs = FakeFileSystem()
    val dir = "/cmds".toPath()
    fs.createDirectories(dir)
    fs.write(dir / "fan-out.md") { writeUtf8("---\nagent: test-agent\nparallel: 4\n---\nBody.") }

    val specs = loadCommandSpecs(dir, setOf("test-agent"), emptySet(), fileSystem = fs)

    specs.single().parallel shouldBe 4
  }

  test("parallel defaults to null when absent") {
    val fs = FakeFileSystem()
    val dir = "/cmds".toPath()
    fs.createDirectories(dir)
    fs.write(dir / "plain.md") { writeUtf8("---\nagent: test-agent\n---\nBody.") }

    val spec = loadCommandSpecs(dir, setOf("test-agent"), emptySet(), fileSystem = fs).single()

    spec.parallel shouldBe null
  }

  test("rejects parallel less than 1") {
    val fs = FakeFileSystem()
    val dir = "/cmds".toPath()
    fs.createDirectories(dir)
    fs.write(dir / "bad-par.md") { writeUtf8("---\nagent: test-agent\nparallel: 0\n---\nBody.") }

    val ex =
      shouldThrow<CommandLoadException> { loadCommandSpecs(dir, setOf("test-agent"), emptySet(), fileSystem = fs) }

    (ex.errors.single() as CommandLoadError.Malformed).message shouldContain "parallel"
  }

  test("rejects negative parallel") {
    val fs = FakeFileSystem()
    val dir = "/cmds".toPath()
    fs.createDirectories(dir)
    fs.write(dir / "neg-par.md") { writeUtf8("---\nagent: test-agent\nparallel: -2\n---\nBody.") }

    val ex =
      shouldThrow<CommandLoadException> { loadCommandSpecs(dir, setOf("test-agent"), emptySet(), fileSystem = fs) }

    (ex.errors.single() as CommandLoadError.Malformed).message shouldContain "parallel"
  }

  test("rejects parallel greater than 32") {
    val fs = FakeFileSystem()
    val dir = "/cmds".toPath()
    fs.createDirectories(dir)
    fs.write(dir / "huge-par.md") { writeUtf8("---\nagent: test-agent\nparallel: 33\n---\nBody.") }

    val ex =
      shouldThrow<CommandLoadException> { loadCommandSpecs(dir, setOf("test-agent"), emptySet(), fileSystem = fs) }

    (ex.errors.single() as CommandLoadError.Malformed).message shouldContain "parallel"
  }

  test("accepts parallel boundary values 1 and 32") {
    val fs = FakeFileSystem()
    val dir = "/cmds".toPath()
    fs.createDirectories(dir)
    fs.write(dir / "min.md") { writeUtf8("---\nagent: a\nparallel: 1\n---\nbody") }
    fs.write(dir / "max.md") { writeUtf8("---\nagent: a\nparallel: 32\n---\nbody") }

    val specs = loadCommandSpecs(dir, setOf("a"), emptySet(), fileSystem = fs)

    specs.first { it.name == "min" }.parallel shouldBe 1
    specs.first { it.name == "max" }.parallel shouldBe 32
  }

  // ── version frontmatter ─────────────────────────────────────────────────────

  test("loads command with no version frontmatter as null") {
    val fs = FakeFileSystem()
    val dir = "/test/cmds".toPath()
    fs.createDirectories(dir)
    fs.write(dir / "v.md") { writeUtf8("---\nagent: a\n---\nbody") }

    val cmds = loadCommandSpecs(dir, knownAgentIds = setOf("a"), reservedNames = builtIns, fileSystem = fs)

    cmds[0].version shouldBe null
  }

  test("loads command with valid version frontmatter") {
    val fs = FakeFileSystem()
    val dir = "/test/cmds".toPath()
    fs.createDirectories(dir)
    fs.write(dir / "v.md") { writeUtf8("---\nagent: a\nversion: 1.2.3\n---\nbody") }

    val cmds = loadCommandSpecs(dir, knownAgentIds = setOf("a"), reservedNames = builtIns, fileSystem = fs)

    cmds[0].version shouldBe Semver(1, 2, 3)
  }

  test("loads command with invalid version frontmatter as null (graceful degrade)") {
    val fs = FakeFileSystem()
    val dir = "/test/cmds".toPath()
    fs.createDirectories(dir)
    fs.write(dir / "v.md") { writeUtf8("---\nagent: a\nversion: not-a-version\n---\nbody") }

    val cmds = loadCommandSpecs(dir, knownAgentIds = setOf("a"), reservedNames = builtIns, fileSystem = fs)

    cmds[0].version shouldBe null
  }
}
