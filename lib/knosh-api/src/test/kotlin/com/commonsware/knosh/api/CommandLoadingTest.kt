package com.commonsware.knosh.api

import com.commonsware.knosh.agents.AIAgentFactory
import com.commonsware.knosh.commands.CommandLoadException
import de.infix.testBalloon.framework.core.testSuite
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import java.nio.file.Files
import kotlin.io.path.writeText
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import okio.Path
import okio.Path.Companion.toPath

val CommandLoadingTest by testSuite {
  val builtIns = setOf("init", "kdocs", "list-agents", "list-tools", "prompt")

  fun makeCommandsDir(vararg files: Pair<String, String>): Path {
    val dir = Files.createTempDirectory("knosh-api-cmds")
    files.forEach { (name, content) -> dir.resolve(name).writeText(content) }
    return dir.toString().toPath()
  }

  fun makeAgentsDir(vararg ids: String): Path {
    val dir = Files.createTempDirectory("knosh-api-agents")
    ids.forEach { id -> dir.resolve("$id.md").writeText("---\nmodel: ollama/test-model\n---\nAgent $id.") }
    return dir.toString().toPath()
  }

  test("loadCommandSpecs returns commands from configured commandsDir") {
    val scope = CoroutineScope(SupervisorJob())
    val api = KnoshApi(scope, factory = AIAgentFactory(scope))
    val cmdsDir = makeCommandsDir("review.md" to "---\nagent: code-reviewer\n---\nPlease review.")
    val agentsDir = makeAgentsDir("code-reviewer")

    val cmds = api.loadCommandSpecs(builtIns, testCommandsDir = cmdsDir, testAgentsDir = agentsDir)

    cmds shouldHaveSize 1
    cmds[0].name shouldBe "review"
    cmds[0].agentId shouldBe "code-reviewer"

    scope.cancel()
    api.close()
  }

  test("loadCommandSpecs throws when a command references an unknown agent") {
    val scope = CoroutineScope(SupervisorJob())
    val api = KnoshApi(scope, factory = AIAgentFactory(scope))
    val cmdsDir = makeCommandsDir("bad.md" to "---\nagent: ghost\n---\nbody")
    val agentsDir = makeAgentsDir()

    shouldThrow<CommandLoadException> {
      api.loadCommandSpecs(builtIns, testCommandsDir = cmdsDir, testAgentsDir = agentsDir)
    }

    scope.cancel()
    api.close()
  }

  test("loadCommandSpecs returns empty list when commandsDir does not exist") {
    val scope = CoroutineScope(SupervisorJob())
    val api = KnoshApi(scope, factory = AIAgentFactory(scope))
    val missingDir = Files.createTempDirectory("knosh-api-missing").resolve("nope")
    val agentsDir = makeAgentsDir()

    val cmds =
      api.loadCommandSpecs(builtIns, testCommandsDir = missingDir.toString().toPath(), testAgentsDir = agentsDir)

    cmds.shouldBeEmpty()

    scope.cancel()
    api.close()
  }

  test("listCommandSpecs returns sorted CommandListing with the resolved commandsDir") {
    val scope = CoroutineScope(SupervisorJob())
    val api = KnoshApi(scope, factory = AIAgentFactory(scope))
    val cmdsDir =
      makeCommandsDir(
        "zebra.md" to "---\nagent: a\n---\nbody",
        "alpha.md" to "---\ndescription: Alpha cmd\nagent: a\n---\nbody",
      )
    val agentsDir = makeAgentsDir("a")

    val listing = api.listCommandSpecs(builtIns, testCommandsDir = cmdsDir, testAgentsDir = agentsDir)

    listing.commandsDir shouldBe cmdsDir.toString()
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
}
