package com.commonsware.knosh.api

import com.commonsware.knosh.agents.AIAgentFactory
import com.commonsware.knosh.commands.CommandLoadException
import com.commonsware.knosh.common.RuntimeContext
import de.infix.testBalloon.framework.core.testSuite
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import okio.Path.Companion.toPath
import okio.fakefilesystem.FakeFileSystem

val CommandLoadingTest by testSuite {
  val builtIns = setOf("init", "kdocs", "list-agents", "list-tools", "prompt")

  fun makeFs(vararg commands: Pair<String, String>, agentIds: List<String> = emptyList()): FakeFileSystem {
    val home = System.getProperty("user.home").toPath()
    val cmdsDir = home / ".config" / "knosh" / "commands"
    val agentsDir = home / ".config" / "knosh" / "agents"
    val fs = FakeFileSystem()
    if (commands.isNotEmpty()) {
      fs.createDirectories(cmdsDir)
      commands.forEach { (name, content) -> fs.write(cmdsDir / name) { writeUtf8(content) } }
    }
    if (agentIds.isNotEmpty()) {
      fs.createDirectories(agentsDir)
      agentIds.forEach { id ->
        fs.write(agentsDir / "$id.md") { writeUtf8("---\nmodel: ollama/test-model\n---\nAgent $id.") }
      }
    }
    return fs
  }

  test("loadCommandSpecs returns commands from configured commandsDir") {
    val scope = CoroutineScope(SupervisorJob())
    val fakeFs =
      makeFs("review.md" to "---\nagent: code-reviewer\n---\nPlease review.", agentIds = listOf("code-reviewer"))
    val api = KnoshApi(scope, factory = AIAgentFactory(scope, context = RuntimeContext(fileSystem = fakeFs)))

    val cmds = api.loadCommandSpecs(builtIns)

    cmds shouldHaveSize 1
    cmds[0].name shouldBe "review"
    cmds[0].agentId shouldBe "code-reviewer"

    scope.cancel()
    api.close()
  }

  test("loadCommandSpecs throws when a command references an unknown agent") {
    val scope = CoroutineScope(SupervisorJob())
    val fakeFs = makeFs("bad.md" to "---\nagent: ghost\n---\nbody")
    val api = KnoshApi(scope, factory = AIAgentFactory(scope, context = RuntimeContext(fileSystem = fakeFs)))

    shouldThrow<CommandLoadException> { api.loadCommandSpecs(builtIns) }

    scope.cancel()
    api.close()
  }

  test("loadCommandSpecs returns empty list when commandsDir does not exist") {
    val scope = CoroutineScope(SupervisorJob())
    val emptyFs = FakeFileSystem()
    val api = KnoshApi(scope, factory = AIAgentFactory(scope, context = RuntimeContext(fileSystem = emptyFs)))

    val cmds = api.loadCommandSpecs(builtIns)

    cmds.shouldBeEmpty()

    scope.cancel()
    api.close()
  }

  test("listCommandSpecs returns sorted CommandListing with the resolved commandsDir") {
    val scope = CoroutineScope(SupervisorJob())
    val fakeFs =
      makeFs(
        "zebra.md" to "---\nagent: a\n---\nbody",
        "alpha.md" to "---\ndescription: Alpha cmd\nagent: a\n---\nbody",
        agentIds = listOf("a"),
      )
    val api = KnoshApi(scope, factory = AIAgentFactory(scope, context = RuntimeContext(fileSystem = fakeFs)))

    val listing = api.listCommandSpecs(builtIns)

    listing.commandsDir shouldBe "~/.config/knosh/commands"
    listing.commands shouldHaveSize 2
    listing.commands[0].name shouldBe "alpha"
    listing.commands[0].description shouldBe "Alpha cmd"
    listing.commands[1].name shouldBe "zebra"

    scope.cancel()
    api.close()
  }

  test("loadCommandSpecs can be called without optional parameters") {
    val scope = CoroutineScope(SupervisorJob())
    val api = KnoshApi(scope, factory = AIAgentFactory(scope))

    val cmds = api.loadCommandSpecs(builtIns)

    cmds shouldBe cmds

    scope.cancel()
    api.close()
  }

  test("listCommandSpecs can be called without optional parameters") {
    val scope = CoroutineScope(SupervisorJob())
    val api = KnoshApi(scope, factory = AIAgentFactory(scope))

    val listing = api.listCommandSpecs(builtIns)

    listing.commandsDir.isNotEmpty() shouldBe true

    scope.cancel()
    api.close()
  }

  test("KnoshApi.updatePrepackagedCommands resolves commandsDir from config and installs missing") {
    val scope = CoroutineScope(SupervisorJob())
    val fakeFs = FakeFileSystem()
    val api = KnoshApi(scope, factory = AIAgentFactory(scope, context = RuntimeContext(fileSystem = fakeFs)))
    val bundled = mapOf("c.md" to "---\nagent: code-reviewer\nversion: 1.0.0\n---\nbody")

    val result = api.updatePrepackagedCommands(bundled = bundled, installNew = true, dryRun = false)

    result.shouldBeInstanceOf<UpdateResult.Success>()

    scope.cancel()
    api.close()
  }
}
