package com.commonsware.knosh.app

import com.commonsware.knosh.agents.AIAgentFactory
import com.commonsware.knosh.agents.McpSessions
import com.commonsware.knosh.common.RuntimeContext
import kotlinx.coroutines.CoroutineScope
import okio.fakefilesystem.FakeFileSystem

/**
 * A [PromptedCommand] `mcpSessionsOpener` for tests: an empty [McpSessions], obtained via the real production path
 * against an unconfigured (no `mcp:`) factory over a [FakeFileSystem]. Keeps command tests from touching the real
 * filesystem or the machine's actual `knosh.json`.
 */
internal val testMcpSessionsOpener: suspend (agentId: String, scope: CoroutineScope) -> McpSessions = { _, scope ->
  AIAgentFactory(scope, context = RuntimeContext(fileSystem = FakeFileSystem())).openMcpSessions()
}

/** A [PromptedCommand] `mcpSessionsCloser` for tests: closes [McpSessions] via its real [McpSessions.close]. */
internal val testMcpSessionsCloser: suspend (McpSessions) -> Unit = { it.close() }
