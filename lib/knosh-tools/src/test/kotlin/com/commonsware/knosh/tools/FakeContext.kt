package com.commonsware.knosh.tools

import com.commonsware.knosh.common.RuntimeContext
import kotlin.time.Duration
import kotlinx.datetime.Clock
import kotlinx.datetime.Instant
import okio.Path.Companion.toPath
import okio.fakefilesystem.FakeFileSystem

internal class TestClock : Clock {
  private var currentTime = Instant.fromEpochMilliseconds(1000000000000)

  fun advance(duration: Duration) {
    currentTime = currentTime.plus(duration)
  }

  override fun now(): Instant = currentTime
}

internal class FakeContext : AutoCloseable {
  val clock = TestClock()
  val fakeFs = FakeFileSystem()
  val workDir = "/work".toPath()
  val context: RuntimeContext

  init {
    fakeFs.createDirectories(workDir)
    context = RuntimeContext(fileSystem = fakeFs, workingDir = workDir)
  }

  override fun close() = fakeFs.checkNoOpenFiles()
}
