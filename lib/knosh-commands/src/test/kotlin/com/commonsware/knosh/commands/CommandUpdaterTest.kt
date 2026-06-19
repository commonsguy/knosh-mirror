package com.commonsware.knosh.commands

import de.infix.testBalloon.framework.core.testSuite
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.types.shouldBeInstanceOf
import okio.Path.Companion.toPath
import okio.fakefilesystem.FakeFileSystem

val CommandUpdaterTest by testSuite {
  val dir = "/test/cmds".toPath()

  test("returns empty list for empty input") {
    val fs = FakeFileSystem()
    fs.createDirectories(dir)

    updatePrepackagedCommands(dir, emptyMap(), installNew = true, dryRun = false, fileSystem = fs).shouldBeEmpty()
  }

  test("bundled command with no version frontmatter is skipped") {
    val fs = FakeFileSystem()
    fs.createDirectories(dir)
    val bundled = mapOf("c.md" to "---\nagent: a\n---\nbody")

    val outcomes = updatePrepackagedCommands(dir, bundled, installNew = true, dryRun = false, fileSystem = fs)

    outcomes shouldHaveSize 1
    outcomes[0].filename shouldBe "c.md"
    outcomes[0].shouldBeInstanceOf<CommandUpdateOutcome.SkippedBundledHasNoVersion>()
    fs.exists(dir / "c.md") shouldBe false
  }

  test("bundled command with unparseable version is skipped") {
    val fs = FakeFileSystem()
    fs.createDirectories(dir)
    val bundled = mapOf("c.md" to "---\nagent: a\nversion: not-a-version\n---\nbody")

    val outcomes = updatePrepackagedCommands(dir, bundled, installNew = true, dryRun = false, fileSystem = fs)

    outcomes[0].shouldBeInstanceOf<CommandUpdateOutcome.SkippedBundledHasNoVersion>()
  }

  test("on-disk command without frontmatter is treated as user-modified") {
    val fs = FakeFileSystem()
    fs.createDirectories(dir)
    fs.write(dir / "c.md") { writeUtf8("body with no frontmatter") }
    val bundled = mapOf("c.md" to "---\nagent: a\nversion: 1.0.0\n---\nbody")

    val outcomes = updatePrepackagedCommands(dir, bundled, installNew = true, dryRun = false, fileSystem = fs)

    outcomes shouldHaveSize 1
    outcomes[0].shouldBeInstanceOf<CommandUpdateOutcome.SkippedUserModified>()
  }

  test("installs missing file when installNew=true") {
    val fs = FakeFileSystem()
    fs.createDirectories(dir)
    val content = "---\nagent: a\nversion: 1.0.0\n---\nbody"
    val bundled = mapOf("c.md" to content)

    val outcomes = updatePrepackagedCommands(dir, bundled, installNew = true, dryRun = false, fileSystem = fs)

    val outcome = outcomes[0]
    outcome.shouldBeInstanceOf<CommandUpdateOutcome.Installed>()
    outcome.version shouldBe Semver(1, 0, 0)
    fs.read(dir / "c.md") { readUtf8() } shouldBe content
  }

  test("does not install missing file when installNew=false") {
    val fs = FakeFileSystem()
    fs.createDirectories(dir)
    val bundled = mapOf("c.md" to "---\nagent: a\nversion: 1.0.0\n---\nbody")

    val outcomes = updatePrepackagedCommands(dir, bundled, installNew = false, dryRun = false, fileSystem = fs)

    outcomes[0].shouldBeInstanceOf<CommandUpdateOutcome.SkippedNotInstalled>()
    fs.exists(dir / "c.md") shouldBe false
  }

  test("skips file when on-disk has no version (user modified)") {
    val fs = FakeFileSystem()
    fs.createDirectories(dir)
    fs.write(dir / "c.md") { writeUtf8("---\nagent: a\n---\nmodified") }
    val bundled = mapOf("c.md" to "---\nagent: a\nversion: 1.0.0\n---\nbundled")

    val outcomes = updatePrepackagedCommands(dir, bundled, installNew = true, dryRun = false, fileSystem = fs)

    outcomes[0].shouldBeInstanceOf<CommandUpdateOutcome.SkippedUserModified>()
    fs.read(dir / "c.md") { readUtf8() } shouldContain "modified"
  }

  test("skips file when on-disk has unparseable version (treated as user modified)") {
    val fs = FakeFileSystem()
    fs.createDirectories(dir)
    fs.write(dir / "c.md") { writeUtf8("---\nagent: a\nversion: oops\n---\nmodified") }
    val bundled = mapOf("c.md" to "---\nagent: a\nversion: 1.0.0\n---\nbundled")

    val outcomes = updatePrepackagedCommands(dir, bundled, installNew = true, dryRun = false, fileSystem = fs)

    outcomes[0].shouldBeInstanceOf<CommandUpdateOutcome.SkippedUserModified>()
  }

  test("replaces file when bundled version is newer") {
    val fs = FakeFileSystem()
    fs.createDirectories(dir)
    fs.write(dir / "c.md") { writeUtf8("---\nagent: a\nversion: 0.5.0\n---\nold") }
    val newContent = "---\nagent: a\nversion: 1.0.0\n---\nnew"
    val bundled = mapOf("c.md" to newContent)

    val outcomes = updatePrepackagedCommands(dir, bundled, installNew = true, dryRun = false, fileSystem = fs)

    val outcome = outcomes[0]
    outcome.shouldBeInstanceOf<CommandUpdateOutcome.Updated>()
    outcome.from shouldBe Semver(0, 5, 0)
    outcome.to shouldBe Semver(1, 0, 0)
    fs.read(dir / "c.md") { readUtf8() } shouldBe newContent
  }

  test("skips file when bundled version equals on-disk version") {
    val fs = FakeFileSystem()
    fs.createDirectories(dir)
    fs.write(dir / "c.md") { writeUtf8("---\nagent: a\nversion: 1.0.0\n---\nold") }
    val bundled = mapOf("c.md" to "---\nagent: a\nversion: 1.0.0\n---\nnew")

    val outcomes = updatePrepackagedCommands(dir, bundled, installNew = true, dryRun = false, fileSystem = fs)

    val outcome = outcomes[0]
    outcome.shouldBeInstanceOf<CommandUpdateOutcome.SkippedAlreadyCurrent>()
    outcome.version shouldBe Semver(1, 0, 0)
    fs.read(dir / "c.md") { readUtf8() } shouldContain "old"
  }

  test("skips file when bundled version is older than on-disk") {
    val fs = FakeFileSystem()
    fs.createDirectories(dir)
    fs.write(dir / "c.md") { writeUtf8("---\nagent: a\nversion: 2.0.0\n---\nnewer") }
    val bundled = mapOf("c.md" to "---\nagent: a\nversion: 1.0.0\n---\nolder")

    val outcomes = updatePrepackagedCommands(dir, bundled, installNew = true, dryRun = false, fileSystem = fs)

    outcomes[0].shouldBeInstanceOf<CommandUpdateOutcome.SkippedAlreadyCurrent>()
    fs.read(dir / "c.md") { readUtf8() } shouldContain "newer"
  }

  test("dryRun does not write on Installed") {
    val fs = FakeFileSystem()
    fs.createDirectories(dir)
    val bundled = mapOf("c.md" to "---\nagent: a\nversion: 1.0.0\n---\nbody")

    val outcomes = updatePrepackagedCommands(dir, bundled, installNew = true, dryRun = true, fileSystem = fs)

    outcomes[0].shouldBeInstanceOf<CommandUpdateOutcome.Installed>()
    fs.exists(dir / "c.md") shouldBe false
  }

  test("dryRun does not write on Updated") {
    val fs = FakeFileSystem()
    fs.createDirectories(dir)
    fs.write(dir / "c.md") { writeUtf8("---\nagent: a\nversion: 0.5.0\n---\nold") }
    val bundled = mapOf("c.md" to "---\nagent: a\nversion: 1.0.0\n---\nnew")

    val outcomes = updatePrepackagedCommands(dir, bundled, installNew = true, dryRun = true, fileSystem = fs)

    outcomes[0].shouldBeInstanceOf<CommandUpdateOutcome.Updated>()
    fs.read(dir / "c.md") { readUtf8() } shouldContain "old"
  }

  test("preserves input order in output") {
    val fs = FakeFileSystem()
    fs.createDirectories(dir)
    val bundled =
      linkedMapOf("z.md" to "---\nagent: a\nversion: 1.0.0\n---\nz", "a.md" to "---\nagent: a\nversion: 1.0.0\n---\na")

    val outcomes = updatePrepackagedCommands(dir, bundled, installNew = true, dryRun = false, fileSystem = fs)

    outcomes.map { it.filename } shouldBe listOf("z.md", "a.md")
  }

  // ── message getters ─────────────────────────────────────────────────────────

  test("Installed.message format (non-dry-run)") {
    val outcome = CommandUpdateOutcome.Installed("review-plan.md", Semver(1, 2, 3), dryRun = false)

    outcome.message shouldBe "Installed: review-plan.md (1.2.3)"
  }

  test("Installed.message format (dry-run)") {
    val outcome = CommandUpdateOutcome.Installed("review-plan.md", Semver(1, 2, 3), dryRun = true)

    outcome.message shouldBe "[dry-run] Would install: review-plan.md (1.2.3)"
  }

  test("SkippedNotInstalled.message format") {
    val outcome = CommandUpdateOutcome.SkippedNotInstalled("review-plan.md", Semver(1, 2, 3))

    outcome.message shouldBe "Skipped: review-plan.md (--no-install)"
  }

  test("SkippedUserModified.message format") {
    val outcome = CommandUpdateOutcome.SkippedUserModified("review-plan.md")

    outcome.message shouldBe "Skipped: review-plan.md (user-modified)"
  }

  test("Updated.message format (non-dry-run)") {
    val outcome = CommandUpdateOutcome.Updated("review-plan.md", Semver(0, 5, 0), Semver(1, 0, 0), dryRun = false)

    outcome.message shouldBe "Updated: review-plan.md (0.5.0 → 1.0.0)"
  }

  test("Updated.message format (dry-run)") {
    val outcome = CommandUpdateOutcome.Updated("review-plan.md", Semver(0, 5, 0), Semver(1, 0, 0), dryRun = true)

    outcome.message shouldBe "[dry-run] Would update: review-plan.md (0.5.0 → 1.0.0)"
  }

  test("SkippedAlreadyCurrent.message format") {
    val outcome = CommandUpdateOutcome.SkippedAlreadyCurrent("review-plan.md", Semver(1, 0, 0))

    outcome.message shouldBe "Skipped: review-plan.md (already 1.0.0)"
  }

  test("SkippedBundledHasNoVersion.message format") {
    val outcome = CommandUpdateOutcome.SkippedBundledHasNoVersion("review-plan.md")

    outcome.message shouldBe "Skipped: review-plan.md (bundled has no version)"
  }

  // ── extractVersion edge cases via decideOne ─────────────────────────────────

  test("content with no frontmatter is treated as bundled has no version") {
    val fs = FakeFileSystem()
    fs.createDirectories(dir)
    val bundled = mapOf("c.md" to "just a plain body, no frontmatter at all")

    val outcomes = updatePrepackagedCommands(dir, bundled, installNew = true, dryRun = false, fileSystem = fs)

    outcomes[0].shouldBeInstanceOf<CommandUpdateOutcome.SkippedBundledHasNoVersion>()
  }

  test("content with malformed YAML in frontmatter is treated as bundled has no version") {
    val fs = FakeFileSystem()
    fs.createDirectories(dir)
    val bundled = mapOf("c.md" to "---\nagent: [unterminated\n---\nbody")

    val outcomes = updatePrepackagedCommands(dir, bundled, installNew = true, dryRun = false, fileSystem = fs)

    outcomes[0].shouldBeInstanceOf<CommandUpdateOutcome.SkippedBundledHasNoVersion>()
  }

  // ── write failure wrapping ──────────────────────────────────────────────────

  test("write IOException is wrapped as CommandUpdateException") {
    val fs = ReadOnlyFakeFileSystem()
    fs.createDirectories(dir)
    val bundled = mapOf("c.md" to "---\nagent: a\nversion: 1.0.0\n---\nbody")

    val ex =
      shouldThrow<CommandUpdateException> {
        updatePrepackagedCommands(dir, bundled, installNew = true, dryRun = false, fileSystem = fs)
      }

    ex.message!! shouldContain "Failed to write"
    ex.cause.shouldBeInstanceOf<okio.IOException>()
  }

  // ── default fileSystem parameter accessor ───────────────────────────────────

  test("default fileSystem parameter accepts call without explicit arg") {
    val outcomes =
      updatePrepackagedCommands(
        commandsDir = "/nonexistent/knosh/commands/path".toPath(),
        bundled = emptyMap(),
        installNew = false,
        dryRun = true,
      )

    outcomes.shouldBeEmpty()
  }
}

private class ReadOnlyFakeFileSystem : okio.ForwardingFileSystem(okio.fakefilesystem.FakeFileSystem()) {
  override fun sink(file: okio.Path, mustCreate: Boolean): okio.Sink = throw okio.IOException("read-only")
}
