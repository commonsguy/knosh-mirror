package com.commonsware.koogler.app

import dev.shivathapaa.logger.core.LogEvent
import dev.shivathapaa.logger.formatters.LogEventFormatter
import dev.shivathapaa.logger.sink.LogSink
import java.io.BufferedWriter
import java.io.File
import java.io.FileWriter
import java.time.LocalDate

/**
 * A [LogSink] that appends formatted log events to a date-named file within a configurable directory.
 *
 * The log file is named `YYYY-MM-DD.log` based on the current date when the sink is created. If [logDir] does not
 * exist, it is created. The file is opened in append mode so multiple runs on the same day accumulate.
 *
 * @param logDir The directory in which the log file is written.
 * @param formatter Converts each [LogEvent] to a single string line; a timestamp prefix is prepended automatically.
 */
internal class FileSink(logDir: File, formatter: LogEventFormatter) : LogSink {
  private val writer: BufferedWriter
  private val timestampedFormatter = TimestampedFormatter(formatter)

  init {
    logDir.mkdirs()
    val file = File(logDir, "${LocalDate.now()}.log")
    writer = BufferedWriter(FileWriter(file, true))
  }

  /** Formats [event] and appends it as a single line to the log file. */
  override fun emit(event: LogEvent) {
    writer.write(timestampedFormatter.format(event))
    writer.newLine()
    writer.flush()
  }

  /** Flushes buffered data to disk. */
  override fun flush() {
    writer.flush()
  }
}
