package com.commonsware.knosh.app

import de.infix.testBalloon.framework.core.testSuite
import dev.shivathapaa.logger.api.LogLevel
import dev.shivathapaa.logger.core.LogContext
import dev.shivathapaa.logger.core.LogEvent
import dev.shivathapaa.logger.formatters.LogFormatters
import io.kotest.matchers.booleans.shouldBeTrue
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldEndWith
import io.kotest.matchers.string.shouldMatch
import io.kotest.matchers.string.shouldStartWith
import java.time.LocalDate
import kotlin.io.path.createTempDirectory
import okio.FileSystem
import okio.Path.Companion.toPath
import okio.buffer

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
    val dir = createTempDirectory("knosh-sink-test").toString().toPath()
    val sink = FileSink(dir, LogFormatters.compact(showEmoji = false))

    sink.emit(sampleEvent())
    sink.flush()

    val expectedName = "${LocalDate.now()}.log"

    FileSystem.SYSTEM.exists(dir / expectedName).shouldBeTrue()
  }

  test("FileSink writes formatted event content to the file") {
    val dir = createTempDirectory("knosh-sink-test").toString().toPath()
    val sink = FileSink(dir, LogFormatters.compact(showEmoji = false))

    sink.emit(sampleEvent("hello from test"))
    sink.flush()

    val expectedName = "${LocalDate.now()}.log"

    FileSystem.SYSTEM.source(dir / expectedName).buffer().use { it.readUtf8() } shouldContain "hello from test"
  }

  test("FileSink creates non-existent log directory") {
    val parent = createTempDirectory("knosh-sink-test").toString().toPath()
    val dir = parent / "nested" / "log" / "dir"
    val sink = FileSink(dir, LogFormatters.compact(showEmoji = false))

    sink.emit(sampleEvent())
    sink.flush()

    FileSystem.SYSTEM.exists(dir).shouldBeTrue()
  }

  test("TimestampedFormatter output ends with inner formatter output") {
    val event = sampleEvent("inner content")
    val inner = LogFormatters.compact(showEmoji = false)
    val formatter = TimestampedFormatter(inner)

    val output = formatter.format(event)

    output shouldEndWith inner.format(event)
  }

  test("TimestampedFormatter prepends a space-separated prefix before inner output") {
    val event = sampleEvent("test")
    val inner = LogFormatters.compact(showEmoji = false)
    val formatter = TimestampedFormatter(inner)

    val output = formatter.format(event)
    val innerOutput = inner.format(event)

    output shouldBe "${output.substringBefore(" $innerOutput")} $innerOutput"
  }

  test("TimestampedFormatter timestamp at epoch zero is 1970-01-01T00:00:00Z") {
    val event = sampleEvent("epoch").copy(timestamp = 0L)
    val formatter = TimestampedFormatter(LogFormatters.compact(showEmoji = false))

    val output = formatter.format(event)

    output shouldStartWith "1970-01-01T00:00:00Z"
  }

  test("FileSink writes timestamp prefix to log file") {
    val dir = createTempDirectory("knosh-sink-test").toString().toPath()
    val sink = FileSink(dir, LogFormatters.compact(showEmoji = false))

    val event = sampleEvent("ts-test")

    sink.emit(event)
    sink.flush()

    val expectedName = "${LocalDate.now()}.log"
    val content = FileSystem.SYSTEM.source(dir / expectedName).buffer().use { it.readUtf8() }.trim()
    val pattern = Regex("""^\d{4}-\d{2}-\d{2}T\d{2}:\d{2}:\d{2}(\.\d{1,3})?Z .*""")

    content shouldMatch pattern
  }
}
