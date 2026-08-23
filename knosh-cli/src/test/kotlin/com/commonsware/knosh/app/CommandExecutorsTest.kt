package com.commonsware.knosh.app

import com.commonsware.knosh.agents.AIAgentFactory
import com.commonsware.knosh.agents.McpServerSpec
import com.commonsware.knosh.api.AddMcpResult
import com.commonsware.knosh.api.InitResult
import com.commonsware.knosh.api.KnoshApi
import com.commonsware.knosh.api.UpdateResult
import com.commonsware.knosh.common.RuntimeContext
import de.infix.testBalloon.framework.core.testSuite
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import okio.fakefilesystem.FakeFileSystem

val CommandExecutorsTest by testSuite {
  test("listAgentsExecutor() invokes listAgents via the injected KnoshApi") {
    val scope = CoroutineScope(SupervisorJob())
    val executor = listAgentsExecutor { s ->
      KnoshApi(s, factory = AIAgentFactory(s, context = RuntimeContext(fileSystem = FakeFileSystem())))
    }

    val listing = executor()

    listing.agentsDir shouldBe "~/.config/knosh/agents"

    scope.cancel()
  }

  test("updateExecutor() invokes updatePrepackagedCommands via the injected KnoshApi") {
    val scope = CoroutineScope(SupervisorJob())
    val executor = updateExecutor { s ->
      KnoshApi(s, factory = AIAgentFactory(s, context = RuntimeContext(fileSystem = FakeFileSystem())))
    }

    val result = executor(false, true, emptyMap())

    result.shouldBeInstanceOf<UpdateResult.Success>()

    scope.cancel()
  }

  test("initExecutor() invokes initKnoshConfig via the injected RuntimeContext") {
    val fakeFs = FakeFileSystem()
    val executor = initExecutor(RuntimeContext(fileSystem = fakeFs))

    val result = executor(false, emptyMap())

    result.shouldBeInstanceOf<InitResult.Success>()
  }

  test("addMcpExecutor() invokes addMcpServer via the injected RuntimeContext") {
    val fakeFs = FakeFileSystem()
    val executor = addMcpExecutor(RuntimeContext(fileSystem = fakeFs))

    val result = executor("docs", McpServerSpec(url = "https://mcp.example.com/v1"), false, false)

    result.shouldBeInstanceOf<AddMcpResult.Success>()
  }
}
