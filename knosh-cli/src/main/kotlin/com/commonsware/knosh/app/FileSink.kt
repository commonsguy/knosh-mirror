package com.commonsware.knosh.app

import dev.shivathapaa.logger.core.LogEvent
import dev.shivathapaa.logger.formatters.LogEventFormatter
import dev.shivathapaa.logger.sink.LogSink
import java.time.LocalDate
import okio.FileSystem
import okio.Path
import okio.buffer

/**
 * A [LogSink] that appends formatted log events to a date-named file within a configurable directory.
 *
 * The log file is named `YYYY-MM-DD.log` based on the current date when the sink is created. If [logDir] does not
 * exist, it is created. The file is opened in append mode so multiple runs on the same day accumulate.
 *
 * @param logDir The directory in which the log file is written.
 * @param formatter Converts each [LogEvent] to a single string line; a timestamp prefix is prepended automatically.
 * @param fileSystem The filesystem to use for writing; defaults to [FileSystem.SYSTEM].
 */
internal class FileSink(
  logDir: Path,
  formatter: LogEventFormatter,
  private val fileSystem: FileSystem = FileSystem.SYSTEM,
) : LogSink {
  private val sink = run {
    fileSystem.createDirectories(logDir)
    fileSystem.appendingSink(logDir / "${LocalDate.now()}.log").buffer()
  }
  private val timestampedFormatter = TimestampedFormatter(formatter)

  /** Formats [event] and appends it as a single line to the log file. */
  override fun emit(event: LogEvent) {
    sink.writeUtf8(timestampedFormatter.format(event))
    sink.writeUtf8("\n")
    sink.flush()
  }

  /** Flushes buffered data to disk. */
  override fun flush() {
    sink.flush()
  }
}
