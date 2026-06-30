package com.commonsware.knosh.tools

import ai.koog.agents.core.tools.SimpleTool
import ai.koog.agents.core.tools.Tool
import ai.koog.agents.core.tools.annotations.LLMDescription
import ai.koog.agents.core.tools.validate
import ai.koog.serialization.typeToken
import com.commonsware.knosh.common.RuntimeContext
import dev.drewhamilton.poko.Poko
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import okio.Buffer
import okio.BufferedSource
import okio.Path.Companion.toPath
import okio.buffer

private const val DEFAULT_READ_LIMIT = 2000
private const val MAX_LINE_LENGTH = 2000
private const val MAX_LINE_SUFFIX = "... (line truncated to 2000 chars)"
private const val DEFAULT_MAX_BYTES = 50 * 1024
private const val BYTES_PER_KB = 1024
private const val BINARY_SAMPLE_SIZE = 4096
private const val BINARY_NON_PRINTABLE_THRESHOLD = 0.3
private const val SUGGESTION_MAX = 3
private const val UNSIGNED_BYTE_MASK = 0xFF
private const val TAB_BYTE = 0x09
private const val SHIFT_OUT_BYTE = 14
private const val FIRST_PRINTABLE_BYTE = 0x20

private val BINARY_EXTENSIONS =
  setOf(
    "7z",
    "a",
    "bin",
    "class",
    "dat",
    "dll",
    "doc",
    "docx",
    "exe",
    "gz",
    "jar",
    "lib",
    "o",
    "obj",
    "odp",
    "ods",
    "odt",
    "ppt",
    "pptx",
    "pyc",
    "pyo",
    "so",
    "tar",
    "war",
    "wasm",
    "xls",
    "xlsx",
    "zip",
  )

// Raw string is exempt from MaxLineLength per project Detekt config (excludeRawStrings: true)
private val DESCRIPTION =
  """
  You MUST use this tool to read text files or directory listings from the local filesystem. You do not have access to a shell, Bash, or any command-line tools — do not guess file contents.

  Usage:
  - The filePath parameter must be an absolute path.
  - By default, this tool returns up to 2000 lines from the start of the file.
  - The offset parameter is the line number to start from (1-indexed).
  - To read later sections, call this tool again with a larger offset.
  - Use the grep tool to find specific content in large files or files with long lines.
  - If you are unsure of the correct file path, use the glob tool to look up filenames by glob pattern.
  - Contents are returned with each line prefixed by its line number as `<line>: <content>`. For example, if a file has contents "foo\n", you will receive "1: foo\n". For directories, entries are returned one per line (without line numbers) with a trailing `/` for subdirectories.
  - Any line longer than 2000 characters is truncated.
  - Call this tool in parallel when you know there are multiple files you want to read.
  - Avoid tiny repeated slices (30 line chunks). If you need more context, read a larger window.
  """
    .trimIndent()

/**
 * Tool that reads text files or directory listings from the local filesystem, capping its output at a configurable
 * number of bytes.
 *
 * @param dispatcher the coroutine dispatcher used for file I/O
 * @param context the runtime context
 * @param maxBytes the maximum number of output bytes to emit before the content is capped; defaults to 51200 (50 KB)
 */
public class TextReadTool(
  private val dispatcher: CoroutineDispatcher,
  private val context: RuntimeContext,
  private val maxBytes: Int = DEFAULT_MAX_BYTES,
) : SimpleTool<TextReadTool.Args>(argsType = typeToken<Args>(), name = "text-read", description = DESCRIPTION),
  LimitConfigurable {
  @Serializable
  @Poko
  public class Args(
    @property:LLMDescription("REQUIRED. The absolute path to the file or directory to read.")
    public val filePath: String,
    @property:LLMDescription("REQUIRED. The line number to start reading from (1-indexed).") public val offset: Int,
    @property:LLMDescription("OPTIONAL. The maximum number of lines to read. Defaults to 2000.")
    public val limit: Int = DEFAULT_READ_LIMIT,
  ) : HasFilesystemPaths {
    override fun getFilesystemPaths(): List<String> = listOf(filePath)
  }

  override fun withLimits(limits: ToolLimits): Tool<*, *> =
    TextReadTool(dispatcher, context, limits.textReadMaxBytes)

  override suspend fun execute(args: Args): String {
    validate(args.offset >= 1) { "offset must be greater than or equal to 1" }
    validate(args.limit >= 1) { "limit must be greater than or equal to 1" }

    return withContext(dispatcher) {
      val path = args.filePath.toPath().let { if (it.isAbsolute) it else context.workingDir / args.filePath }

      checkExists(path)

      if (context.fileSystem.metadata(path).isDirectory) {
        readDirectory(path, args)
      } else {
        validate(!isBinaryFile(path)) { "Cannot read binary file: $path" }
        readTextFile(path, args)
      }
    }
  }

  private fun checkExists(path: okio.Path) {
    validate(context.fileSystem.exists(path)) {
      val suggestions = findSuggestions(path)

      if (suggestions.isNotEmpty()) {
        "File not found: $path\n\nDid you mean one of these?\n${suggestions.joinToString("\n")}"
      } else {
        "File not found: $path"
      }
    }
  }

  private fun findSuggestions(path: okio.Path): List<String> {
    val parent = path.parent

    return if (parent == null || !context.fileSystem.exists(parent)) {
      emptyList()
    } else {
      val base = path.name.lowercase()

      context.fileSystem
        .list(parent)
        .map { it.name }
        .filter { entry ->
          val entryLower = entry.lowercase()
          entryLower.contains(base) || base.contains(entryLower)
        }
        .take(SUGGESTION_MAX)
        .map { (parent / it).toString() }
    }
  }

  private fun readDirectory(path: okio.Path, args: Args): String {
    val entries =
      context.fileSystem
        .list(path)
        .map { entry ->
          val meta = context.fileSystem.metadata(entry)
          if (meta.isDirectory) entry.name + "/" else entry.name
        }
        .sorted()

    val start = args.offset - 1
    val sliced = entries.drop(start).take(args.limit)
    val truncated = start + sliced.size < entries.size

    val footer =
      if (truncated) {
        val lastShown = args.offset + sliced.size - 1
        "\n(Showing ${sliced.size} of ${entries.size} entries." +
          " Use 'offset' parameter to read beyond entry $lastShown)"
      } else {
        "\n(${entries.size} entries)"
      }

    return buildString {
      append("<path>$path</path>\n")
      append("<type>directory</type>\n")
      append("<entries>\n")
      append(sliced.joinToString("\n"))
      append(footer)
      append("\n</entries>")
    }
  }

  private fun isBinaryFile(path: okio.Path): Boolean {
    val binaryByExtension = path.name.substringAfterLast('.', "").lowercase() in BINARY_EXTENSIONS
    val fileSize = context.fileSystem.metadata(path).size ?: 0L

    return binaryByExtension || (fileSize > 0 && isBinaryByContent(path, fileSize))
  }

  private fun isBinaryByContent(path: okio.Path, fileSize: Long): Boolean {
    val sampleSize = minOf(BINARY_SAMPLE_SIZE.toLong(), fileSize).toInt()
    val buffer = Buffer()
    context.fileSystem.source(path).use { source -> source.read(buffer, sampleSize.toLong()) }
    val bytes = buffer.readByteArray()

    if (bytes.any { (it.toInt() and UNSIGNED_BYTE_MASK) == 0 }) return true

    val nonPrintable = bytes.count { b ->
      val unsigned = b.toInt() and UNSIGNED_BYTE_MASK
      unsigned < TAB_BYTE || (unsigned in SHIFT_OUT_BYTE..<FIRST_PRINTABLE_BYTE)
    }

    return nonPrintable.toDouble() / sampleSize > BINARY_NON_PRINTABLE_THRESHOLD
  }

  private data class CollectResult(
    val lines: List<String>,
    val lineNumber: Int,
    val truncatedByBytes: Boolean,
    val hasMoreLines: Boolean,
  )

  @Suppress("LoopWithTooManyJumpStatements")
  private fun collectLines(source: BufferedSource, args: Args): CollectResult {
    val start = args.offset - 1
    val lines = mutableListOf<String>()
    var lineNumber = 0
    var bytesRead = 0
    var truncatedByBytes = false
    var hasMoreLines = false

    while (!hasMoreLines) {
      val raw = source.readUtf8Line() ?: break

      lineNumber++

      if (lineNumber <= start) continue

      if (lines.size >= args.limit) {
        hasMoreLines = true
      } else {
        val line = if (raw.length > MAX_LINE_LENGTH) raw.substring(0, MAX_LINE_LENGTH) + MAX_LINE_SUFFIX else raw
        val lineBytes = "$lineNumber: $line".toByteArray(Charsets.UTF_8).size + 1

        if (bytesRead + lineBytes > maxBytes) {
          truncatedByBytes = true
          hasMoreLines = true
        } else {
          lines.add(line)
          bytesRead += lineBytes
        }
      }
    }

    return CollectResult(lines, lineNumber, truncatedByBytes, hasMoreLines)
  }

  private fun readTextFile(path: okio.Path, args: Args): String {
    val result = context.fileSystem.source(path).buffer().use { collectLines(it, args) }

    validate(result.lineNumber >= args.offset || args.offset == 1) {
      "Offset ${args.offset} is out of range for this file (${result.lineNumber} lines)"
    }

    val lastReadLine = args.offset + result.lines.size - 1
    val nextOffset = lastReadLine + 1

    val footer =
      when {
        result.truncatedByBytes -> {
          "\n\n(Output capped at ${maxBytes / BYTES_PER_KB} KB." +
            " Showing lines ${args.offset}-$lastReadLine. Use offset=$nextOffset to continue.)"
        }

        result.hasMoreLines -> {
          "\n\n(Showing lines ${args.offset}-$lastReadLine." + " Use offset=$nextOffset to continue.)"
        }

        else -> {
          "\n\n(End of file - total ${result.lineNumber} lines)"
        }
      }

    val content = result.lines.mapIndexed { index, line -> "${index + args.offset}: $line" }.joinToString("\n")

    return buildString {
      append("<path>$path</path>\n")
      append("<type>file</type>\n")
      append("<content>\n")
      append(content)
      append(footer)
      append("\n</content>")
    }
  }
}
