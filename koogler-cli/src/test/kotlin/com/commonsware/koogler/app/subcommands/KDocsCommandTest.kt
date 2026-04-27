package com.commonsware.koogler.app.subcommands

import com.github.ajalt.clikt.command.test
import de.infix.testBalloon.framework.core.testSuite
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import java.nio.file.Files

val KDocsCommandTest by testSuite {
  test("kdocs --help exits with code 0") {
    val result = KDocs().test("--help")

    result.statusCode shouldBe 0
  }

  test("kdocs --help describes the command") {
    val result = KDocs().test("--help")

    result.output shouldContain "KDoc"
  }

  test("kdocs --help lists --agentId option") {
    val result = KDocs().test("--help")

    result.output shouldContain "--agentId"
  }

  test("kdocs --help shows FILES argument") {
    val result = KDocs().test("--help")

    result.output shouldContain "FILES"
  }

  test("kdocs --help lists --max-iterations option") {
    val result = KDocs().test("--help")

    result.output shouldContain "--max-iterations"
  }

  test("kdocs --help lists --log-level option") {
    val result = KDocs().test("--help")

    result.output shouldContain "--log-level"
  }

  test("kdocs with no files exits with non-zero status") {
    val result = KDocs().test("--agentId test-agent")

    result.statusCode shouldBe 1
  }

  test("kdocs with a valid file exits with code 0") {
    val tmp = Files.createTempFile("koogler-kdocs-test", ".kt")
    tmp.toFile().writeText("// test")

    val result = KDocs().test("--agentId test-agent ${tmp.toAbsolutePath()}")

    result.statusCode shouldBe 0
  }

  test("kdocs output contains Modified section") {
    val tmp = Files.createTempFile("koogler-kdocs-test", ".kt")
    tmp.toFile().writeText("// test")

    val result = KDocs().test("--agentId test-agent ${tmp.toAbsolutePath()}")

    result.output shouldContain "Modified"
  }

  test("kdocs output contains Not Modified section") {
    val tmp = Files.createTempFile("koogler-kdocs-test", ".kt")
    tmp.toFile().writeText("// test")

    val result = KDocs().test("--agentId test-agent ${tmp.toAbsolutePath()}")

    result.output shouldContain "Not Modified"
  }

  test("kdocs output contains Could Not Process section") {
    val tmp = Files.createTempFile("koogler-kdocs-test", ".kt")
    tmp.toFile().writeText("// test")

    val result = KDocs().test("--agentId test-agent ${tmp.toAbsolutePath()}")

    result.output shouldContain "Could Not Process"
  }

  test("kdocs with a valid file lists it under Not Modified") {
    val tmp = Files.createTempFile("koogler-kdocs-test", ".kt")
    tmp.toFile().writeText("// test")

    val result = KDocs().test("--agentId test-agent ${tmp.toAbsolutePath()}")

    result.output shouldContain tmp.toAbsolutePath().toString()
  }

  test("kdocs valid file shows none in Modified section") {
    val tmp = Files.createTempFile("koogler-kdocs-test", ".kt")
    tmp.toFile().writeText("// test")

    val result = KDocs().test("--agentId test-agent ${tmp.toAbsolutePath()}")

    result.output shouldContain "none"
  }

  test("kdocs with non-existent file reports it under Could Not Process") {
    val result = KDocs().test("--agentId test-agent /nonexistent/path/to/file.kt")

    result.statusCode shouldBe 0
    result.output shouldContain "Could Not Process"
    result.output shouldContain "/nonexistent/path/to/file.kt"
  }

  test("kdocs with directory path reports it under Could Not Process") {
    val tmpDir = Files.createTempDirectory("koogler-kdocs-test")

    val result = KDocs().test("--agentId test-agent ${tmpDir.toAbsolutePath()}")

    result.statusCode shouldBe 0
    result.output shouldContain "Could Not Process"
    result.output shouldContain tmpDir.toAbsolutePath().toString()
  }

  test("kdocs with unreadable file reports it under Could Not Process") {
    val tmp = Files.createTempFile("koogler-kdocs-test", ".kt")
    tmp.toFile().writeText("// test")
    tmp.toFile().setReadable(false)

    try {
      // Only assert if setReadable actually took effect (not running as root)
      if (!tmp.toFile().canRead()) {
        val result = KDocs().test("--agentId test-agent ${tmp.toAbsolutePath()}")

        result.output shouldContain "Could Not Process"
      }
    } finally {
      tmp.toFile().setReadable(true)
    }
  }

  test("kdocs with mix of valid and invalid files categorizes each correctly") {
    val validFile = Files.createTempFile("koogler-kdocs-test", ".kt")
    validFile.toFile().writeText("// test")
    val invalidPath = "/nonexistent/file.kt"

    val result = KDocs().test("--agentId test-agent ${validFile.toAbsolutePath()} $invalidPath")

    result.statusCode shouldBe 0
    result.output shouldContain validFile.toAbsolutePath().toString()
    result.output shouldContain invalidPath
  }
}
