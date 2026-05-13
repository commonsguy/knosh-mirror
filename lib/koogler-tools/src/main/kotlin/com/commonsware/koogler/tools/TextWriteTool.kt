package com.commonsware.koogler.tools

import ai.koog.agents.core.tools.SimpleTool
import ai.koog.agents.core.tools.annotations.LLMDescription
import ai.koog.serialization.typeToken
import dev.drewhamilton.poko.Poko
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable

private val DESCRIPTION =
  """
  You MUST use this tool to write a new file or overwrite an existing file on the local filesystem. You do not have access to a shell, Bash, or any command-line tools — do not attempt to write files by any other means.

  Usage:
  - This tool will overwrite the existing file if there is one at the provided path.
  - If this is an existing file, you MUST use the text-read tool first to read the file's contents. This tool will fail if you did not read the file first.
  - ALWAYS prefer editing existing files with the text-edit tool. NEVER write new files unless explicitly required.
  - Only use emojis if the user explicitly requests it. Avoid writing emojis to files unless asked.
  """
    .trimIndent()

private const val LONG_CONTENT_THRESHOLD = 200
private const val CONTENT_PREFIX_LENGTH = 80

@Suppress("ReturnCount")
private fun maybeRedact(text: String): String {
  val newlineIndex = text.indexOf('\n')
  val hasNewline = newlineIndex >= 0
  val isLong = text.length > LONG_CONTENT_THRESHOLD
  if (!hasNewline && !isLong) return text
  val cutAt =
    when {
      hasNewline && isLong -> minOf(newlineIndex, CONTENT_PREFIX_LENGTH)
      hasNewline -> newlineIndex
      else -> CONTENT_PREFIX_LENGTH
    }
  return "${text.take(cutAt)}<redacted: ${text.length} chars>"
}

public class TextWriteTool(private val dispatcher: CoroutineDispatcher) :
  SimpleTool<TextWriteTool.Args>(argsType = typeToken<Args>(), name = "text-write", description = DESCRIPTION) {
  @Serializable
  @Poko
  public class Args(
    @property:LLMDescription("REQUIRED. The content to write to the file.") public val content: String,
    @property:LLMDescription("REQUIRED. The absolute path to the file to write (must be absolute, not relative).")
    public val filePath: String,
  ) : HasFilesystemPaths, LoggableContent {
    override fun getFilesystemPaths(): List<String> = listOf(filePath)

    override fun logContent(truncateLongFields: Boolean): String =
      if (truncateLongFields) {
        "Args(filePath=$filePath, content=${maybeRedact(content)})"
      } else {
        toString()
      }
  }

  override suspend fun execute(args: Args): String {
    withContext(dispatcher) {
      val path =
        Path.of(args.filePath).let { if (it.isAbsolute) it else Path.of(System.getProperty("user.dir")).resolve(it) }

      path.parent?.let { Files.createDirectories(it) }

      Files.writeString(path, args.content, StandardCharsets.UTF_8)
    }

    return "Wrote file successfully."
  }
}
