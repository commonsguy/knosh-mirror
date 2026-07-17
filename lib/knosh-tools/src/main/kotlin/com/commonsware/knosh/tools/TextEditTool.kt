package com.commonsware.knosh.tools

import ai.koog.agents.core.tools.SimpleTool
import ai.koog.agents.core.tools.annotations.LLMDescription
import ai.koog.serialization.typeToken
import com.commonsware.knosh.common.RuntimeContext
import com.commonsware.knosh.tools.util.resolvePath
import dev.drewhamilton.poko.Poko
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import okio.buffer

// Raw string is exempt from MaxLineLength per project Detekt config (excludeRawStrings: true)
private val DESCRIPTION =
  """
  You MUST use this tool to make changes to existing text files. You do not have access to a shell, Bash, or any command-line tools — do not attempt to edit files by any other means.

  Usage:
   - The tool replaces the first (or all) occurrence(s) of oldString with newString.
   - oldString must match exactly, including whitespace, indentation, and line endings.
   - If the string is not found, the tool fails immediately; re-read the file and retry
     with the exact content.
   - Pass oldString="" to create a new file or overwrite an existing one with newString.
   - Only use emojis if the user explicitly requests it.
  """
    .trimIndent()

private fun detectLineEnding(text: String): String = if (text.contains("\r\n")) "\r\n" else "\n"

private fun normalizeLineEndings(text: String): String = text.replace("\r\n", "\n")

private fun convertLineEndings(text: String, ending: String): String =
  if (ending == "\n") text else text.replace("\n", "\r\n")

private fun countOccurrences(content: String, search: String): Int {
  var count = 0
  var index = 0

  while (true) {
    index = content.indexOf(search, index)
    if (index == -1) break
    count++
    index += search.length
  }

  return count
}

private fun replaceFirst(content: String, search: String, replacement: String): String {
  val index = content.indexOf(search)

  return content.substring(0, index) + replacement + content.substring(index + search.length)
}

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

/**
 * Tool that performs exact-string replacement in a file, following Claude Code's "exact match + fast failure + retry"
 * approach. Line endings are normalised to the file's existing style before matching, so LF-only old_string values
 * match CRLF files without error.
 *
 * @param dispatcher the coroutine dispatcher used for file I/O
 * @param context the runtime context
 */
public class TextEditTool(private val dispatcher: CoroutineDispatcher, private val context: RuntimeContext) :
  SimpleTool<TextEditTool.Args>(argsType = typeToken<Args>(), name = "text-edit", description = DESCRIPTION) {

  /**
   * Arguments for [TextEditTool].
   *
   * @property filePath the absolute path to the file to modify
   * @property oldString the text to replace; pass an empty string to create or overwrite the file
   * @property newString the text to replace oldString with; must differ from oldString
   * @property replaceAll when true, all occurrences of oldString are replaced; when false (default), the edit fails if
   *   more than one occurrence is found
   */
  @Serializable
  @Poko
  public class Args(
    @property:LLMDescription("REQUIRED. The absolute path to the file to modify.") public val filePath: String,
    @property:LLMDescription(
      "REQUIRED. The text to replace. Must match exactly. Pass an empty string to create a new file or overwrite an existing one."
    )
    public val oldString: String,
    @property:LLMDescription("REQUIRED. The text to replace it with (must be different from oldString).")
    public val newString: String,
    @property:LLMDescription(
      "OPTIONAL. Replace all occurrences of oldString. Defaults to false. " +
        "When false, the edit fails if oldString appears more than once."
    )
    public val replaceAll: Boolean = false,
  ) : HasFilesystemPaths, LoggableContent {
    override fun getFilesystemPaths(): List<String> = listOf(filePath)

    override fun logContent(truncateLongFields: Boolean): String =
      if (truncateLongFields) {
        "Args(filePath=$filePath, oldString=${maybeRedact(oldString)}," +
          " newString=${maybeRedact(newString)}, replaceAll=$replaceAll)"
      } else {
        toString()
      }
  }

  /**
   * Performs exact-string replacement in the file at [Args.filePath]. When [Args.oldString] is empty, the file is
   * created or overwritten with [Args.newString].
   *
   * @param args the file path, old string, new string, and replace-all flag
   * @return a success message, or an error message describing why the edit could not be applied
   */
  override suspend fun execute(args: Args): String =
    withContext(dispatcher) {
      if (args.oldString == args.newString) {
        return@withContext "No changes to make: old_string and new_string are exactly the same."
      }

      val path = resolvePath(args.filePath, context.workingDir, context.userHome)

      if (args.oldString.isEmpty()) {
        path.parent?.let { context.fileSystem.createDirectories(it) }
        context.fileSystem.write(path) { writeUtf8(args.newString) }
        return@withContext "Edited file successfully."
      }

      if (!context.fileSystem.exists(path)) {
        return@withContext "File does not exist. Current working directory: ${context.workingDir}"
      }

      if (context.fileSystem.metadata(path).isDirectory) {
        return@withContext "Path is a directory, not a file: $path"
      }

      val content = context.fileSystem.source(path).buffer().use { it.readUtf8() }
      val ending = detectLineEnding(content)
      val normalizedContent = normalizeLineEndings(content)
      val normalizedOld = normalizeLineEndings(args.oldString)
      val normalizedNew = normalizeLineEndings(args.newString)
      val count = countOccurrences(normalizedContent, normalizedOld)

      when {
        count == 0 -> "String to replace not found in file."

        count > 1 && !args.replaceAll ->
          "Found $count matches of the string to replace, but replace_all is false. " +
            "To replace all occurrences, set replace_all to true. " +
            "To replace only one occurrence, please provide more context to uniquely identify the instance."

        else -> {
          val replaced =
            if (args.replaceAll) {
              normalizedContent.replace(normalizedOld, normalizedNew)
            } else {
              replaceFirst(normalizedContent, normalizedOld, normalizedNew)
            }

          context.fileSystem.write(path) { writeUtf8(convertLineEndings(replaced, ending)) }
          "Edited file successfully."
        }
      }
    }
}
