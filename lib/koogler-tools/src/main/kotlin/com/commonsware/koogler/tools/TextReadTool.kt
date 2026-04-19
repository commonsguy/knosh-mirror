package com.commonsware.koogler.tools

import ai.koog.agents.core.tools.SimpleTool
import ai.koog.agents.core.tools.annotations.LLMDescription
import ai.koog.agents.core.tools.validate
import ai.koog.serialization.typeToken
import dev.drewhamilton.poko.Poko
import java.io.BufferedReader
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.exists
import kotlin.io.path.extension
import kotlin.io.path.isDirectory
import kotlin.io.path.name
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable

private const val DEFAULT_READ_LIMIT = 2000
private const val MAX_LINE_LENGTH = 2000
private const val MAX_LINE_SUFFIX = "... (line truncated to 2000 chars)"
private const val MAX_BYTES = 50 * 1024
private const val MAX_BYTES_KB = MAX_BYTES / 1024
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

public class TextReadTool(private val dispatcher: CoroutineDispatcher) :
  SimpleTool<TextReadTool.Args>(argsType = typeToken<Args>(), name = "text-read", description = DESCRIPTION) {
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

  override suspend fun execute(args: Args): String {
    validate(args.offset >= 1) { "offset must be greater than or equal to 1" }
    validate(args.limit >= 1) { "limit must be greater than or equal to 1" }

    return withContext(dispatcher) {
      val path =
        Path.of(args.filePath).let { if (it.isAbsolute) it else Path.of(System.getProperty("user.dir")).resolve(it) }

      checkExists(path)

      if (path.isDirectory()) {
        readDirectory(path, args)
      } else {
        validate(!isBinaryFile(path)) { "Cannot read binary file: $path" }
        readTextFile(path, args)
      }
    }
  }

  private fun checkExists(path: Path) {
    validate(path.exists()) {
      val suggestions = findSuggestions(path)

      if (suggestions.isNotEmpty()) {
        "File not found: $path\n\nDid you mean one of these?\n${suggestions.joinToString("\n")}"
      } else {
        "File not found: $path"
      }
    }
  }

  private fun findSuggestions(path: Path): List<String> {
    val parent = path.parent

    return if (parent == null || !parent.exists()) {
      emptyList()
    } else {
      val base = path.name.lowercase()

      Files.newDirectoryStream(parent).use { stream ->
        stream
          .map { it.name }
          .filter { entry ->
            val entryLower = entry.lowercase()
            entryLower.contains(base) || base.contains(entryLower)
          }
          .take(SUGGESTION_MAX)
          .map { parent.resolve(it).toString() }
      }
    }
  }

  private fun readDirectory(path: Path, args: Args): String {
    val entries =
      Files.newDirectoryStream(path).use { stream ->
        stream.map { entry -> if (entry.isDirectory()) entry.name + "/" else entry.name }.sorted()
      }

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

  private fun isBinaryFile(path: Path): Boolean {
    val binaryByExtension = path.extension.lowercase() in BINARY_EXTENSIONS
    val fileSize = Files.size(path)

    return binaryByExtension || (fileSize > 0 && isBinaryByContent(path, fileSize))
  }

  private fun isBinaryByContent(path: Path, fileSize: Long): Boolean {
    val sampleSize = minOf(BINARY_SAMPLE_SIZE.toLong(), fileSize).toInt()
    val bytes = ByteArray(sampleSize)

    Files.newInputStream(path).use { it.read(bytes, 0, sampleSize) }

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

  private fun collectLines(reader: BufferedReader, args: Args): CollectResult {
    val start = args.offset - 1
    val lines = mutableListOf<String>()
    var lineNumber = 0
    var bytesRead = 0
    var truncatedByBytes = false
    var hasMoreLines = false

    val iter = reader.lineSequence().iterator()

    while (iter.hasNext() && !hasMoreLines) {
      val raw = iter.next()

      lineNumber++

      if (lineNumber <= start) continue

      if (lines.size >= args.limit) {
        hasMoreLines = true
      } else {
        val line = if (raw.length > MAX_LINE_LENGTH) raw.substring(0, MAX_LINE_LENGTH) + MAX_LINE_SUFFIX else raw
        val lineBytes = "$lineNumber: $line".toByteArray(Charsets.UTF_8).size + 1

        if (bytesRead + lineBytes > MAX_BYTES) {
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

  private fun readTextFile(path: Path, args: Args): String {
    val result = Files.newBufferedReader(path, StandardCharsets.UTF_8).use { collectLines(it, args) }

    validate(result.lineNumber >= args.offset || args.offset == 1) {
      "Offset ${args.offset} is out of range for this file (${result.lineNumber} lines)"
    }

    val lastReadLine = args.offset + result.lines.size - 1
    val nextOffset = lastReadLine + 1

    val footer =
      when {
        result.truncatedByBytes -> {
          "\n\n(Output capped at $MAX_BYTES_KB KB." +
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
