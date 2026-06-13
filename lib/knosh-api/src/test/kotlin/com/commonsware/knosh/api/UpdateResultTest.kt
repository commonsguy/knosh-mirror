package com.commonsware.knosh.api

import com.commonsware.knosh.commands.CommandUpdateOutcome
import com.commonsware.knosh.commands.Semver
import de.infix.testBalloon.framework.core.testSuite
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.types.shouldBeInstanceOf
import java.io.IOException
import okio.ForwardingFileSystem
import okio.Path
import okio.Path.Companion.toPath
import okio.Sink
import okio.fakefilesystem.FakeFileSystem

val UpdateResultTest by testSuite {
  val dir = "/cmds".toPath()

  test("updatePrepackagedCommands returns Success with outcomes when commandsDir exists") {
    val fs = FakeFileSystem()
    fs.createDirectories(dir)
    val bundled = mapOf("c.md" to "---\nagent: a\nversion: 1.0.0\n---\nbody")

    val result =
      updatePrepackagedCommands(
        commandsDir = dir,
        bundled = bundled,
        installNew = true,
        dryRun = false,
        fileSystem = fs,
      )

    result.shouldBeInstanceOf<UpdateResult.Success>()
    result.commandsDir shouldBe dir
    result.outcomes shouldHaveSize 1
    result.outcomes[0].shouldBeInstanceOf<CommandUpdateOutcome.Installed>()
  }

  test("updatePrepackagedCommands returns Success and creates commandsDir when missing") {
    val fs = FakeFileSystem()
    val bundled = mapOf("c.md" to "---\nagent: a\nversion: 1.0.0\n---\nbody")

    val result =
      updatePrepackagedCommands(
        commandsDir = dir,
        bundled = bundled,
        installNew = true,
        dryRun = false,
        fileSystem = fs,
      )

    result.shouldBeInstanceOf<UpdateResult.Success>()
    fs.exists(dir / "c.md") shouldBe true
  }

  test("updatePrepackagedCommands honours dryRun (no writes)") {
    val fs = FakeFileSystem()
    fs.createDirectories(dir)
    val bundled = mapOf("c.md" to "---\nagent: a\nversion: 1.0.0\n---\nbody")

    updatePrepackagedCommands(commandsDir = dir, bundled = bundled, installNew = true, dryRun = true, fileSystem = fs)

    fs.exists(dir / "c.md") shouldBe false
  }

  test("updatePrepackagedCommands returns Failure on I/O error") {
    val fs = ReadOnlyFakeFileSystem()
    fs.createDirectories(dir)
    val bundled = mapOf("c.md" to "---\nagent: a\nversion: 1.0.0\n---\nbody")

    val result =
      updatePrepackagedCommands(
        commandsDir = dir,
        bundled = bundled,
        installNew = true,
        dryRun = false,
        fileSystem = fs,
      )

    result.shouldBeInstanceOf<UpdateResult.Failure>()
  }

  test("updatePrepackagedCommands installed outcome has correct version") {
    val fs = FakeFileSystem()
    fs.createDirectories(dir)
    val bundled = mapOf("c.md" to "---\nagent: a\nversion: 2.3.4\n---\nbody")

    val result =
      updatePrepackagedCommands(
        commandsDir = dir,
        bundled = bundled,
        installNew = true,
        dryRun = false,
        fileSystem = fs,
      )

    result.shouldBeInstanceOf<UpdateResult.Success>()
    val outcome = result.outcomes[0]
    outcome.shouldBeInstanceOf<CommandUpdateOutcome.Installed>()
    outcome.version shouldBe Semver(2, 3, 4)
  }

  test("updatePrepackagedCommands returns Failure when createDirectories throws IOException") {
    val fs = CreateDirsThrowingFileSystem()
    val bundled = mapOf("c.md" to "---\nagent: a\nversion: 1.0.0\n---\nbody")

    val result =
      updatePrepackagedCommands(
        commandsDir = dir,
        bundled = bundled,
        installNew = true,
        dryRun = false,
        fileSystem = fs,
      )

    result.shouldBeInstanceOf<UpdateResult.Failure>()
    result.message shouldContain "permission denied"
  }

  test("updatePrepackagedCommands returns Failure with default message when IOException has no message") {
    val fs = CreateDirsThrowingNoMessageFileSystem()
    val bundled = mapOf("c.md" to "---\nagent: a\nversion: 1.0.0\n---\nbody")

    val result =
      updatePrepackagedCommands(
        commandsDir = dir,
        bundled = bundled,
        installNew = true,
        dryRun = false,
        fileSystem = fs,
      )

    result.shouldBeInstanceOf<UpdateResult.Failure>()
    result.message shouldContain "I/O error"
  }

  test("default fileSystem parameter accepts call without explicit arg") {
    val result =
      updatePrepackagedCommands(
        commandsDir = "/nonexistent/knosh/commands/path".toPath(),
        bundled = emptyMap(),
        installNew = false,
        dryRun = true,
      )

    result.shouldBeInstanceOf<UpdateResult.Success>()
  }
}

private class ReadOnlyFakeFileSystem : ForwardingFileSystem(FakeFileSystem()) {
  override fun sink(file: Path, mustCreate: Boolean): Sink = throw IOException("read-only")
}

private class CreateDirsThrowingFileSystem : ForwardingFileSystem(FakeFileSystem()) {
  override fun createDirectory(dir: Path, mustCreate: Boolean): Unit = throw IOException("permission denied")
}

private class CreateDirsThrowingNoMessageFileSystem : ForwardingFileSystem(FakeFileSystem()) {
  override fun createDirectory(dir: Path, mustCreate: Boolean): Unit = throw IOException()
}
