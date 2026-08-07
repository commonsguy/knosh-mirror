package com.commonsware.knosh.app

import de.infix.testBalloon.framework.core.testSuite
import dev.shivathapaa.logger.formatters.LogFormatters
import io.kotest.matchers.types.shouldBeInstanceOf
import java.nio.file.Files
import okio.Path.Companion.toOkioPath

val DefaultSinkFactoryTest by testSuite {
  test("defaultSinkFactory returns NoOpSink when logDir is null") {
    val sink = defaultSinkFactory(null, LogFormatters.compact(showEmoji = true))

    sink.shouldBeInstanceOf<NoOpSink>()
  }

  test("defaultSinkFactory returns FileSink when logDir is non-null") {
    val tmpDir = Files.createTempDirectory("knosh-default-sink-factory-test")

    val sink = defaultSinkFactory(tmpDir.toOkioPath(), LogFormatters.compact(showEmoji = true))

    sink.shouldBeInstanceOf<FileSink>()
  }
}
