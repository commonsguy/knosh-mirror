package com.commonsware.koogler.agents

import ai.koog.agents.core.tools.Tool
import ai.koog.agents.core.tools.ToolException
import ai.koog.agents.core.tools.fail
import com.commonsware.koogler.tools.HasFilesystemPaths
import com.commonsware.koogler.tools.LoggableContent
import dev.shivathapaa.logger.api.LoggerFactory

private const val LONG_RESULT_THRESHOLD = 200
private const val RESULT_PREFIX_LENGTH = 80

/**
 * A [Tool] decorator that enforces [AgentConfig] permissions and logs each tool call.
 *
 * Wraps [wrapped] transparently, forwarding all [execute] calls after permission checks pass. On each successful
 * execution, emits an INFO log event with the tool name as the message and `args`/`result` attributes. When
 * [logFullToolCalls] is `false`, long content in args is redacted via [LoggableContent.logContent] and result strings
 * longer than [LONG_RESULT_THRESHOLD] characters are logged as their first [RESULT_PREFIX_LENGTH] characters followed
 * by `<redacted: N chars>`.
 */
internal class AgentToolDecorator<A, B>(
  private val wrapped: Tool<A, B>,
  internal val agentConfig: AgentConfig,
  private val logFullToolCalls: Boolean = false,
) : Tool<A, B>(argsType = wrapped.argsType, resultType = wrapped.resultType, descriptor = wrapped.descriptor) {
  private val logger = LoggerFactory.get("koogler.tool")

  /**
   * Checks filesystem path permissions and tool permission rules, then delegates execution to the wrapped tool. Logs
   * the tool name, args, and result at INFO after successful execution.
   *
   * First, if [args] implements [HasFilesystemPaths], each path returned by [HasFilesystemPaths.getFilesystemPaths] is
   * checked against [agentConfig]'s external-directory rules via [isPathAllowed]. Second, [checkToolPermissions]
   * evaluates [agentConfig]'s per-tool permission rules for this tool. Either check may throw
   * [ai.koog.agents.core.tools.ToolException.ValidationFailure] via [fail].
   *
   * @param args the tool arguments supplied by the LLM
   * @return the result from the wrapped tool
   */
  override suspend fun execute(args: A): B {
    val paths = if (args is HasFilesystemPaths) args.getFilesystemPaths() else emptyList()

    for (path in paths) {
      if (!isPathAllowed(path, agentConfig.externalDirectories)) {
        fail("Path not permitted: $path")
      }
    }

    checkToolPermissions(name, paths, agentConfig.permissions)

    @Suppress("detekt:TooGenericExceptionCaught")
    val result =
      try {
        wrapped.execute(args)
      } catch (e: ToolException) {
        throw e
      } catch (t: Throwable) {
        throw KooglerToolException("Tool '$name' failed: ${t.message ?: t::class.simpleName}", t)
      }
    val truncate = !logFullToolCalls
    val argsLog = (args as? LoggableContent)?.logContent(truncate) ?: args.toString()
    val resultString = result.toString()
    val resultLog =
      if (truncate && resultString.length > LONG_RESULT_THRESHOLD) {
        "${resultString.take(RESULT_PREFIX_LENGTH)}<redacted: ${resultString.length} chars>"
      } else {
        resultString
      }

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
}
