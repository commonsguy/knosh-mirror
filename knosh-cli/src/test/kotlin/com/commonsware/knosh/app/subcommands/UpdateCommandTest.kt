package com.commonsware.knosh.app.subcommands

import com.commonsware.knosh.api.UpdateResult
import com.commonsware.knosh.commands.CommandUpdateOutcome
import com.commonsware.knosh.commands.Semver
import com.github.ajalt.clikt.command.test
import de.infix.testBalloon.framework.core.testSuite
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import okio.Path.Companion.toPath

private fun testUpdate(executor: (Boolean, Boolean, Map<String, String>) -> UpdateResult): Update =
  Update(executor = executor)

val UpdateCommandTest by testSuite {
  val cmdsDir = "/tmp/cmds".toPath()

  test("update --help exits with code 0") {
    val result = Update().test("--help")

    result.statusCode shouldBe 0
  }

  test("update --help lists --dry-run and --no-install options") {
    val result = Update().test("--help")

    result.output shouldContain "--dry-run"
    result.output shouldContain "--no-install"
  }

  test("update calls executor with installNew=true and dryRun=false by default") {
    var capturedInstall: Boolean? = null
    var capturedDry: Boolean? = null

    testUpdate { installNew, dryRun, _ ->
        capturedInstall = installNew
        capturedDry = dryRun
        UpdateResult.Success(cmdsDir, emptyList())
      }
      .test("")

    capturedInstall shouldBe true
    capturedDry shouldBe false
  }

  test("update --no-install passes installNew=false") {
    var capturedInstall: Boolean? = null

    testUpdate { installNew, _, _ ->
        capturedInstall = installNew
        UpdateResult.Success(cmdsDir, emptyList())
      }
      .test("--no-install")

    capturedInstall shouldBe false
  }

  test("update --dry-run passes dryRun=true") {
    var capturedDry: Boolean? = null

    testUpdate { _, dryRun, _ ->
        capturedDry = dryRun
        UpdateResult.Success(cmdsDir, emptyList())
      }
      .test("--dry-run")

    capturedDry shouldBe true
  }

  test("update passes bundled commands map to executor") {
    var capturedCommands: Map<String, String>? = null

    testUpdate { _, _, commands ->
        capturedCommands = commands
        UpdateResult.Success(cmdsDir, emptyList())
      }
      .test("")

    val commands = capturedCommands
    commands.shouldNotBeNull()
    commands.keys shouldContain "review-plan.md"
  }

  test("update echoes commands directory path on success") {
    val result = testUpdate { _, _, _ -> UpdateResult.Success(cmdsDir, emptyList()) }.test("")

    result.output shouldContain cmdsDir.toString()
  }

  test("update echoes each outcome's message") {
    val outcomes =
      listOf(
        CommandUpdateOutcome.Installed("a.md", Semver(1, 0, 0), dryRun = false),
        CommandUpdateOutcome.Updated("b.md", Semver(0, 5, 0), Semver(1, 0, 0), dryRun = false),
        CommandUpdateOutcome.SkippedUserModified("c.md"),
      )

    val result = testUpdate { _, _, _ -> UpdateResult.Success(cmdsDir, outcomes) }.test("")

    result.output shouldContain "Installed: a.md"
    result.output shouldContain "Updated: b.md"
    result.output shouldContain "Skipped: c.md"
  }

  test("update exits with non-zero on Failure") {
    val result = testUpdate { _, _, _ -> UpdateResult.Failure("disk full") }.test("")

    result.statusCode shouldBe 1
    result.output shouldContain "disk full"
  }
}
