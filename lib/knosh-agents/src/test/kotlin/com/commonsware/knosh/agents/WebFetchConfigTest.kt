package com.commonsware.knosh.agents

import com.commonsware.knosh.tools.WebFetchConfig
import de.infix.testBalloon.framework.core.testSuite
import io.kotest.matchers.shouldBe
import okio.Path.Companion.toPath
import okio.fakefilesystem.FakeFileSystem

val WebFetchConfigTest by testSuite {
  test("webFetch defaults to a permissive WebFetchConfig when absent") {
    val fs = FakeFileSystem()

    val config =
      loadKnoshConfig(
        globalConfigFile = "/knosh-webfetch/missing.json".toPath(),
        localConfigFile = "/knosh-webfetch/missing2.json".toPath(),
        fileSystem = fs,
      )

    config.webFetch shouldBe WebFetchConfig()
  }

  test("KnoshConfig decodes a webFetch object with both fields") {
    val fs = FakeFileSystem()
    val file = "/knosh-webfetch/webfetch.json".toPath()
    val noLocalConfig = "/knosh-webfetch-no-local/.knosh.json".toPath()

    fs.createDirectories(file.parent!!)
    fs.write(file) {
      writeUtf8("""{"webFetch": {"allowedHosts": ["example.com", "docs.example.com"], "allowInternalHosts": true}}""")
    }

    val config = loadKnoshConfig(globalConfigFile = file, localConfigFile = noLocalConfig, fileSystem = fs)

    config.webFetch shouldBe
      WebFetchConfig(allowedHosts = listOf("example.com", "docs.example.com"), allowInternalHosts = true)
  }
}
