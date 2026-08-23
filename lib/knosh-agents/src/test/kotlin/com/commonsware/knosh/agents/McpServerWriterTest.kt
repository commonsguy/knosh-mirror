package com.commonsware.knosh.agents

import de.infix.testBalloon.framework.core.testSuite
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import okio.Path.Companion.toPath
import okio.fakefilesystem.FakeFileSystem

private val json = Json

private fun parse(text: String): JsonObject = json.parseToJsonElement(text).jsonObject

val McpServerWriterTest by testSuite {
  test("writeMcpServer writes a local argv server matching the §5 shape") {
    val fs = FakeFileSystem()
    val configFile = "/project/.knosh.json".toPath()

    writeMcpServer(configFile, "ksrc", McpServerSpec(command = listOf("npx", "-y", "ksrc-mcp")), force = false, fs)

    val written = parse(fs.read(configFile) { readUtf8() })

    written shouldBe
      parse(
        """
        {
          "mcp": {
            "ksrc": {
              "type": "local",
              "command": ["npx", "-y", "ksrc-mcp"]
            }
          }
        }
        """
          .trimIndent()
      )
  }

  test("writeMcpServer writes a remote --url server") {
    val fs = FakeFileSystem()
    val configFile = "/project/.knosh.json".toPath()

    writeMcpServer(configFile, "docs", McpServerSpec(url = "https://mcp.example.com/v1"), force = false, fs)

    val written = parse(fs.read(configFile) { readUtf8() })

    written shouldBe
      parse(
        """
        {
          "mcp": {
            "docs": {
              "type": "remote",
              "url": "https://mcp.example.com/v1"
            }
          }
        }
        """
          .trimIndent()
      )
  }

  test("writeMcpServer writes a local commandLine server") {
    val fs = FakeFileSystem()
    val configFile = "/project/.knosh.json".toPath()

    writeMcpServer(configFile, "ksrc", McpServerSpec(commandLine = "npx -y ksrc-mcp"), force = false, fs)

    val written = parse(fs.read(configFile) { readUtf8() })

    written shouldBe
      parse(
        """
        {
          "mcp": {
            "ksrc": {
              "type": "local",
              "commandLine": "npx -y ksrc-mcp"
            }
          }
        }
        """
          .trimIndent()
      )
  }

  test("writeMcpServer creates the file when it does not exist") {
    val fs = FakeFileSystem()
    val configFile = "/project/.knosh.json".toPath()

    fs.exists(configFile) shouldBe false

    writeMcpServer(configFile, "ksrc", McpServerSpec(command = listOf("npx", "-y", "ksrc-mcp")), force = false, fs)

    fs.exists(configFile) shouldBe true
  }

  test("writeMcpServer preserves an unrelated top-level key and a sibling mcp entry") {
    val fs = FakeFileSystem()
    val configFile = "/project/.knosh.json".toPath()

    fs.createDirectories(configFile.parent!!)
    fs.write(configFile) {
      writeUtf8(
        """
        {
          "ollamaURL": "http://localhost:11434",
          "mcp": {
            "existing": {
              "type": "local",
              "command": ["echo", "hi"]
            }
          }
        }
        """
          .trimIndent()
      )
    }

    writeMcpServer(configFile, "ksrc", McpServerSpec(command = listOf("npx", "-y", "ksrc-mcp")), force = false, fs)

    val written = parse(fs.read(configFile) { readUtf8() })

    written shouldBe
      parse(
        """
        {
          "ollamaURL": "http://localhost:11434",
          "mcp": {
            "existing": {
              "type": "local",
              "command": ["echo", "hi"]
            },
            "ksrc": {
              "type": "local",
              "command": ["npx", "-y", "ksrc-mcp"]
            }
          }
        }
        """
          .trimIndent()
      )
  }

  test("writeMcpServer rejects a duplicate name without force") {
    val fs = FakeFileSystem()
    val configFile = "/project/.knosh.json".toPath()

    writeMcpServer(configFile, "ksrc", McpServerSpec(command = listOf("echo", "hi")), force = false, fs)

    val ex =
      shouldThrow<ConfigInitException> {
        writeMcpServer(configFile, "ksrc", McpServerSpec(command = listOf("echo", "bye")), force = false, fs)
      }

    ex.message shouldContain "ksrc"
    ex.message shouldContain "--force"
  }

  test("writeMcpServer replaces a duplicate name with force and sets replaced = true") {
    val fs = FakeFileSystem()
    val configFile = "/project/.knosh.json".toPath()

    writeMcpServer(configFile, "ksrc", McpServerSpec(command = listOf("echo", "hi")), force = false, fs)

    val result = writeMcpServer(configFile, "ksrc", McpServerSpec(command = listOf("echo", "bye")), force = true, fs)

    result.replaced shouldBe true

    val written = parse(fs.read(configFile) { readUtf8() })

    written shouldBe
      parse(
        """
        {
          "mcp": {
            "ksrc": {
              "type": "local",
              "command": ["echo", "bye"]
            }
          }
        }
        """
          .trimIndent()
      )
  }

  test("writeMcpServer sets replaced = false on a fresh add") {
    val fs = FakeFileSystem()
    val configFile = "/project/.knosh.json".toPath()

    val result = writeMcpServer(configFile, "ksrc", McpServerSpec(command = listOf("echo", "hi")), force = false, fs)

    result.replaced shouldBe false
  }

  test("writeMcpServer rejects a spec that fails McpServerConfig validation") {
    val fs = FakeFileSystem()
    val configFile = "/project/.knosh.json".toPath()

    val ex = shouldThrow<ConfigInitException> { writeMcpServer(configFile, "bad", McpServerSpec(), force = false, fs) }

    ex.message shouldContain "bad"
  }

  test("writeMcpServer leaves the file unchanged when the pre-write decode check fails") {
    val fs = FakeFileSystem()
    val configFile = "/project/.knosh.json".toPath()
    val original =
      """
      {
        "toolLimits": { "grepTimeoutMillis": -1 }
      }
      """
        .trimIndent()

    fs.createDirectories(configFile.parent!!)
    fs.write(configFile) { writeUtf8(original) }

    val ex =
      shouldThrow<ConfigInitException> {
        writeMcpServer(configFile, "ksrc", McpServerSpec(command = listOf("echo", "hi")), force = false, fs)
      }

    ex.message shouldContain "unchanged"
    fs.read(configFile) { readUtf8() } shouldBe original
  }

  test("writeMcpServer returns entryJson matching the text actually spliced into the file") {
    val fs = FakeFileSystem()
    val configFile = "/project/.knosh.json".toPath()

    val result =
      writeMcpServer(configFile, "ksrc", McpServerSpec(command = listOf("npx", "-y", "ksrc-mcp")), force = false, fs)

    val written = parse(fs.read(configFile) { readUtf8() })
    val splicedEntry = written["mcp"]!!.jsonObject["ksrc"]!!.jsonObject

    parse(result.entryJson) shouldBe splicedEntry
    result.path shouldBe configFile
    result.name shouldBe "ksrc"
  }
}
