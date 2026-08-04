package com.commonsware.knosh.agents

import io.modelcontextprotocol.kotlin.sdk.client.Client
import io.modelcontextprotocol.kotlin.sdk.types.Implementation
import java.io.InputStream
import java.io.OutputStream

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

/** Builds an [McpServerEntry] with sensible test defaults. */
internal fun mcpServerEntry(
  name: String = "test-server",
  command: List<String> = listOf("test-command"),
  enabled: Boolean = true,
  environment: Map<String, String> = emptyMap(),
  timeout: Int? = null,
  required: Boolean = false,
): McpServerEntry =
  McpServerEntry(
    name = name,
    type = "local",
    command = command,
    enabled = enabled,
    environment = environment,
    timeout = timeout,
    required = required,
  )
