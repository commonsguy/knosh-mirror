package com.commonsware.koogler.app

import dev.shivathapaa.logger.core.LogEvent
import dev.shivathapaa.logger.formatters.LogEventFormatter
import dev.shivathapaa.logger.sink.LogSink
import java.io.BufferedWriter
import java.io.File
import java.io.FileWriter
import java.time.LocalDate

/**
 * A [LogSink] that appends formatted log events to a date-named file within
 * a configurable directory.
 *
 * The log file is named `YYYY-MM-DD.log` based on the current date when the
 * sink is created. If [logDir] does not exist, it is created. The file is
 * opened in append mode so multiple runs on the same day accumulate.
 *
 * @property logDir The directory in which the log file is written.
 * @property formatter Converts each [LogEvent] to a single string line.
 */
internal class FileSink(
  logDir: File,
  private val formatter: LogEventFormatter,
) : LogSink {
  private val writer: BufferedWriter

  init {
    logDir.mkdirs()
    val file = File(logDir, "${LocalDate.now()}.log")
    writer = BufferedWriter(FileWriter(file, true))
  }

  /** Formats [event] and appends it as a single line to the log file. */
  override fun emit(event: LogEvent) {
    writer.write(formatter.format(event))
    writer.newLine()
  }

  /** Flushes buffered data to disk. */
  override fun flush() {
    writer.flush()
  }
}
