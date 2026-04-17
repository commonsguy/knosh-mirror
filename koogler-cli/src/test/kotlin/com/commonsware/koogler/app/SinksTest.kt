package com.commonsware.koogler.app

import de.infix.testBalloon.framework.core.testSuite
import dev.shivathapaa.logger.api.LogLevel
import dev.shivathapaa.logger.core.LogContext
import dev.shivathapaa.logger.core.LogEvent
import dev.shivathapaa.logger.formatters.LogFormatters
import io.kotest.matchers.booleans.shouldBeTrue
import io.kotest.matchers.string.shouldContain
import java.io.File
import java.nio.file.Files
import java.time.LocalDate

private fun sampleEvent(message: String = "test message") =
  LogEvent(
    level = LogLevel.INFO,
    loggerName = "test",
    message = message,
    throwable = null,
    attributes = emptyMap(),
    context = LogContext(),
    thread = "test-thread",
    timestamp = System.currentTimeMillis(),
  )

val SinksTest by testSuite {
  test("NoOpSink emit does not throw") {
    val sink = NoOpSink()

    sink.emit(sampleEvent())
  }

  test("FileSink creates log file in the given directory") {
    val dir = Files.createTempDirectory("koogler-sink-test").toFile()
    val sink = FileSink(dir, LogFormatters.compact(showEmoji = false))

    sink.emit(sampleEvent())
    sink.flush()

    val expectedName = "${LocalDate.now()}.log"
    File(dir, expectedName).exists().shouldBeTrue()
  }

  test("FileSink writes formatted event content to the file") {
    val dir = Files.createTempDirectory("koogler-sink-test").toFile()
    val sink = FileSink(dir, LogFormatters.compact(showEmoji = false))

    sink.emit(sampleEvent("hello from test"))
    sink.flush()

    val expectedName = "${LocalDate.now()}.log"
    File(dir, expectedName).readText() shouldContain "hello from test"
  }

  test("FileSink creates non-existent log directory") {
    val parent = Files.createTempDirectory("koogler-sink-test").toFile()
    val dir = File(parent, "nested/log/dir")
    val sink = FileSink(dir, LogFormatters.compact(showEmoji = false))

    sink.emit(sampleEvent())
    sink.flush()

    dir.exists().shouldBeTrue()
  }
}
