package com.commonsware.knosh.agents

import ai.koog.agents.core.tools.Tool
import ai.koog.agents.core.tools.ToolException
import ai.koog.agents.core.tools.fail
import com.commonsware.knosh.common.PermissionCheckException
import com.commonsware.knosh.common.ToolPermission
import com.commonsware.knosh.common.checkToolPermissions
import com.commonsware.knosh.common.isPathAllowed
import com.commonsware.knosh.tools.HasFilesystemPaths
import com.commonsware.knosh.tools.LoggableContent
import dev.shivathapaa.logger.api.LoggerFactory
import okio.Path
import okio.Path.Companion.toPath

private const val LONG_TOOL_RESULT_THRESHOLD = 200
private const val TOOL_RESULT_PREFIX_LENGTH = 80

@Suppress("ReturnCount")
private fun maybeRedact(text: String, full: Boolean): String {
  if (full) return text

  val newlineIndex = text.indexOf('\n')
  val hasNewline = newlineIndex >= 0
  val isLong = text.length > LONG_TOOL_RESULT_THRESHOLD

  if (!hasNewline && !isLong) return text

  val cutAt =
    when {
      hasNewline && isLong -> minOf(newlineIndex, TOOL_RESULT_PREFIX_LENGTH)
      hasNewline -> newlineIndex
      else -> TOOL_RESULT_PREFIX_LENGTH
    }

  return "${text.take(cutAt)}<redacted: ${text.length} chars>"
}

/**
 * A [Tool] decorator that enforces both agent-level and command-level permissions and logs each tool call.
 *
 * Wraps [wrapped] transparently, forwarding all [execute] calls after permission checks pass. On each successful
 * execution, emits an INFO log event with the tool name as the message and `args`/`result` attributes. When
 * [logFullToolCalls] is `false`, long content in args is redacted via [LoggableContent.logContent] and result strings
 * that are longer than 200 characters or contain a newline are truncated: the text up to the first newline or first 80
 * characters (whichever is shorter) is kept, followed by `<redacted: N chars>`.
 *
 * Enforces a dual-gate permission model: both the agent's permissions and the command's permissions must allow a tool
 * invocation for it to proceed. First, [agentConfig]'s permissions are checked. Then, [commandPermissions] and
 * [commandExternalDirectories] are checked independently. Either gate may throw [ToolException.ValidationFailure] via
 * [fail] if a permission is denied.
 */
internal class PermissionCheckDecorator<A, B>(
  private val wrapped: Tool<A, B>,
  internal val agentConfig: AgentConfig,
  private val commandPermissions: Map<String, List<ToolPermission>> = emptyMap(),
  private val commandExternalDirectories: Map<String, Boolean> = emptyMap(),
  private val logFullToolCalls: Boolean = false,
  private val workingDir: Path = System.getProperty("user.dir").toPath(),
  private val userHome: Path = System.getProperty("user.home").toPath(),
) : Tool<A, B>(argsType = wrapped.argsType, resultType = wrapped.resultType, descriptor = wrapped.descriptor) {
  private val logger = LoggerFactory.get("knosh.tool")

  /**
   * Checks filesystem path permissions and tool permission rules, then delegates execution to the wrapped tool. Logs
   * the tool name, args, and result at INFO after successful execution.
   *
   * If [args] implements [HasFilesystemPaths], each path returned by [HasFilesystemPaths.getFilesystemPaths] is first
   * checked against [agentConfig]'s external-directory rules via [isPathAllowed], then [checkToolPermissions] evaluates
   * [agentConfig]'s per-tool permission rules for this tool. [checkCommandPermissions] then applies the same two checks
   * again against the command-level `commandExternalDirectories`/`commandPermissions`, when either is non-empty. Any of
   * these four checks may throw [ai.koog.agents.core.tools.ToolException.ValidationFailure] via [fail].
   *
   * @param args the tool arguments supplied by the LLM
   * @return the result from the wrapped tool
   */
  override suspend fun execute(args: A): B {
    val paths = if (args is HasFilesystemPaths) args.getFilesystemPaths() else emptyList()

    for (path in paths) {
      if (!isPathAllowed(path, agentConfig.externalDirectories, workingDir, userHome)) {
        fail("Path not permitted: $path")
      }
    }

    try {
      checkToolPermissions(name, paths, agentConfig.permissions, workingDir, userHome)
    } catch (e: PermissionCheckException) {
      fail(e.message ?: "permission denied")
    }

    checkCommandPermissions(paths)

    @Suppress("detekt:TooGenericExceptionCaught")
    val result =
      try {
        wrapped.execute(args)
      } catch (e: ToolException) {
        throw e
      } catch (t: Throwable) {
        throw KnoshToolException("Tool '$name' failed: ${t.message ?: t::class.simpleName}", t)
      }
    val truncate = !logFullToolCalls
    val argsLog = (args as? LoggableContent)?.logContent(truncate) ?: args.toString()
    val resultLog = maybeRedact(result.toString(), full = !truncate)

    logger.info(
      attrs = {
        attr("args", argsLog)
        attr("result", resultLog)
      }
    ) {
      name
    }

    return result
  }

  private fun checkCommandPermissions(paths: List<String>) {
    if (commandExternalDirectories.isNotEmpty()) {
      for (path in paths) {
        if (!isPathAllowed(path, commandExternalDirectories, workingDir, userHome)) {
          fail("Path not permitted by command: $path")
        }
      }
    }

    if (commandPermissions.isNotEmpty()) {
      try {
        checkToolPermissions(name, paths, commandPermissions, workingDir, userHome)
      } catch (e: PermissionCheckException) {
        fail(e.message ?: "permission denied by command")
      }
    }
  }
}
