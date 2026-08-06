package com.commonsware.knosh.agents

import ai.koog.agents.core.tools.Tool
import ai.koog.agents.core.tools.annotations.LLMDescription
import ai.koog.serialization.typeToken
import io.modelcontextprotocol.kotlin.sdk.client.Client
import io.modelcontextprotocol.kotlin.sdk.types.Implementation
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.io.PrintStream
import kotlinx.serialization.Serializable

/** A [Process] test double whose liveness and `destroy()` behavior are controlled by the test. */
internal class FakeProcess(
  alive: Boolean = true,
  private val input: InputStream = InputStream.nullInputStream(),
  private val output: OutputStream = OutputStream.nullOutputStream(),
  private val onDestroy: () -> Unit = {},
) : Process() {
  @Volatile private var aliveState = alive

  var destroyCount: Int = 0
    private set

  override fun getOutputStream(): OutputStream = output

  override fun getInputStream(): InputStream = input

  override fun getErrorStream(): InputStream = InputStream.nullInputStream()

  override fun waitFor(): Int = 0

  override fun exitValue(): Int = if (aliveState) throw IllegalThreadStateException() else 0

  override fun destroy() {
    destroyCount++
    aliveState = false
    onDestroy()
  }

  override fun isAlive(): Boolean = aliveState
}

/** An MCP [Client] test double that never connects a transport, so [Client.close] is a safe no-op. */
internal fun fakeMcpClient(): Client = Client(clientInfo = Implementation(name = "fake", version = "1"))

@Serializable internal data class StubMcpToolArgs(@property:LLMDescription("unused") val value: String = "")

/** A minimal Koog [Tool], usable as a fake MCP-discovered tool wherever a test needs one. */
internal class StubMcpTool(name: String) :
  Tool<StubMcpToolArgs, String>(
    argsType = typeToken<StubMcpToolArgs>(),
    resultType = typeToken<String>(),
    name = name,
    description = "stub mcp tool",
  ) {
  override suspend fun execute(args: StubMcpToolArgs): String = "stub"
}

/** Runs [block] with [System.err] captured, restoring it afterward, and returns everything written to it. */
internal suspend fun captureStderr(block: suspend () -> Unit): String {
  val original = System.err
  val buffer = ByteArrayOutputStream()

  System.setErr(PrintStream(buffer))

  try {
    block()
  } finally {
    System.setErr(original)
  }

  return buffer.toString()
}

/** Builds a [LocalMcpServerEntry] with sensible test defaults. */
internal fun mcpServerEntry(
  name: String = "test-server",
  command: List<String> = listOf("test-command"),
  enabled: Boolean = true,
  environment: Map<String, String> = emptyMap(),
  timeout: Int? = null,
  required: Boolean = false,
): McpServerEntry =
  LocalMcpServerEntry(
    name = name,
    command = command,
    enabled = enabled,
    environment = environment,
    timeout = timeout,
    required = required,
  )

/** Builds a [RemoteMcpServerEntry] with sensible test defaults. */
internal fun remoteMcpServerEntry(
  name: String = "test-remote-server",
  url: String = "https://example.com/mcp",
  enabled: Boolean = true,
  headers: Map<String, String> = emptyMap(),
  timeout: Int? = null,
  required: Boolean = false,
): McpServerEntry =
  RemoteMcpServerEntry(
    name = name,
    url = url,
    enabled = enabled,
    headers = headers,
    timeout = timeout,
    required = required,
  )
