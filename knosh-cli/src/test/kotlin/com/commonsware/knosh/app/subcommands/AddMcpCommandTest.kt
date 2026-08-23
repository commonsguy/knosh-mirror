package com.commonsware.knosh.app.subcommands

import com.commonsware.knosh.agents.McpServerSpec
import com.commonsware.knosh.api.AddMcpResult
import com.github.ajalt.clikt.command.test
import de.infix.testBalloon.framework.core.testSuite
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import okio.Path.Companion.toPath

private class CapturedCall(
  var name: String? = null,
  var spec: McpServerSpec? = null,
  var global: Boolean? = null,
  var force: Boolean? = null,
)

private fun testAddMcp(
  result: AddMcpResult = AddMcpResult.Success("/project/.knosh.json".toPath(), "ksrc", "{}", false),
  captured: CapturedCall = CapturedCall(),
): AddMcp =
  AddMcp(
    executor = { name, spec, global, force ->
      captured.name = name
      captured.spec = spec
      captured.global = global
      captured.force = force
      result
    }
  )

val AddMcpCommandTest by testSuite {
  test("add-mcp --help exits with code 0") {
    val result = AddMcp().test("--help")

    result.statusCode shouldBe 0
  }

  test("add-mcp with a local argv invocation reaches the executor with the right spec") {
    val captured = CapturedCall()

    val result = testAddMcp(captured = captured).test("ksrc -- npx -y ksrc-mcp")

    result.statusCode shouldBe 0
    captured.name shouldBe "ksrc"
    captured.spec?.command shouldBe listOf("npx", "-y", "ksrc-mcp")
    captured.spec?.url shouldBe null
  }

  test("add-mcp with a dash-leading token after -- passes it through as argv") {
    val captured = CapturedCall()

    testAddMcp(captured = captured).test("ksrc -- npx -y ksrc-mcp")

    captured.spec?.command shouldBe listOf("npx", "-y", "ksrc-mcp")
  }

  test("add-mcp with --url reaches the executor with a remote spec") {
    val captured = CapturedCall()

    val result = testAddMcp(captured = captured).test("docs --url https://mcp.example.com/v1")

    result.statusCode shouldBe 0
    captured.spec?.url shouldBe "https://mcp.example.com/v1"
    captured.spec?.command shouldBe null
  }

  test("add-mcp accepts --commandLine") {
    val captured = CapturedCall()

    testAddMcp(captured = captured).test("ksrc --commandLine \"npx -y ksrc-mcp\"")

    captured.spec?.commandLine shouldBe "npx -y ksrc-mcp"
  }

  test("add-mcp accepts --command-line") {
    val captured = CapturedCall()

    testAddMcp(captured = captured).test("ksrc --command-line \"npx -y ksrc-mcp\"")

    captured.spec?.commandLine shouldBe "npx -y ksrc-mcp"
  }

  test("add-mcp accepts --timeoutSeconds") {
    val captured = CapturedCall()

    testAddMcp(captured = captured).test("docs --url https://mcp.example.com/v1 --timeoutSeconds 15")

    captured.spec?.timeout shouldBe 15
  }

  test("add-mcp accepts --timeout-seconds") {
    val captured = CapturedCall()

    testAddMcp(captured = captured).test("docs --url https://mcp.example.com/v1 --timeout-seconds 15")

    captured.spec?.timeout shouldBe 15
  }

  test("add-mcp supports repeated --env for a local server") {
    val captured = CapturedCall()

    testAddMcp(captured = captured).test("ksrc --env FOO=bar --env BAZ=qux -- npx -y ksrc-mcp")

    captured.spec?.environment shouldBe mapOf("FOO" to "bar", "BAZ" to "qux")
  }

  test("add-mcp supports repeated --header for a remote server") {
    val captured = CapturedCall()

    testAddMcp(captured = captured).test("docs --url https://mcp.example.com/v1 --header A=1 --header B=2")

    captured.spec?.headers shouldBe mapOf("A" to "1", "B" to "2")
  }

  test("add-mcp --env value may contain '=' after the first") {
    val captured = CapturedCall()

    testAddMcp(captured = captured).test("ksrc --env TOKEN=a=b=c -- npx -y ksrc-mcp")

    captured.spec?.environment shouldBe mapOf("TOKEN" to "a=b=c")
  }

  test("add-mcp maps --required to McpServerSpec.required") {
    val captured = CapturedCall()

    testAddMcp(captured = captured).test("ksrc --required -- npx -y ksrc-mcp")

    captured.spec?.required shouldBe true
  }

  test("add-mcp maps --disabled to McpServerSpec.enabled = false") {
    val captured = CapturedCall()

    testAddMcp(captured = captured).test("ksrc --disabled -- npx -y ksrc-mcp")

    captured.spec?.enabled shouldBe false
  }

  test("add-mcp defaults enabled to true without --disabled") {
    val captured = CapturedCall()

    testAddMcp(captured = captured).test("ksrc -- npx -y ksrc-mcp")

    captured.spec?.enabled shouldBe true
  }

  test("add-mcp maps --global to the executor's global flag") {
    val captured = CapturedCall()

    testAddMcp(captured = captured).test("ksrc --global -- npx -y ksrc-mcp")

    captured.global shouldBe true
  }

  test("add-mcp defaults global to false") {
    val captured = CapturedCall()

    testAddMcp(captured = captured).test("ksrc -- npx -y ksrc-mcp")

    captured.global shouldBe false
  }

  test("add-mcp maps --force to the executor's force flag") {
    val captured = CapturedCall()

    testAddMcp(captured = captured).test("ksrc --force -- npx -y ksrc-mcp")

    captured.force shouldBe true
  }

  test("add-mcp prints the success output with the file path and entry JSON") {
    val result = AddMcpResult.Success("/project/.knosh.json".toPath(), "ksrc", "{\n  \"type\": \"local\"\n}", false)

    val output = testAddMcp(result = result).test("ksrc -- npx -y ksrc-mcp").output

    output shouldContain "Added MCP server 'ksrc'"
    output shouldContain "/project/.knosh.json"
    output shouldContain "\"type\": \"local\""
  }

  test("add-mcp words a --force replacement differently from a fresh add") {
    val result = AddMcpResult.Success("/project/.knosh.json".toPath(), "ksrc", "{}", true)

    val output = testAddMcp(result = result).test("ksrc --force -- npx -y ksrc-mcp").output

    output shouldContain "Replaced MCP server 'ksrc'"
  }

  test("add-mcp fails with a usage error when neither --url, --commandLine, nor argv is supplied") {
    val result = testAddMcp().test("ksrc")

    result.statusCode shouldBe 1
    result.output shouldContain "--url"
    result.output shouldContain "--commandLine"
    result.output shouldContain "argv"
  }

  test("add-mcp fails with a usage error when both --url and argv are supplied") {
    val result = testAddMcp().test("ksrc --url https://mcp.example.com/v1 -- npx -y ksrc-mcp")

    result.statusCode shouldBe 1
  }

  test("add-mcp fails with a usage error when --env is used with a remote server") {
    val result = testAddMcp().test("docs --url https://mcp.example.com/v1 --env FOO=bar")

    result.statusCode shouldBe 1
    result.output shouldContain "--env"
  }

  test("add-mcp fails with a usage error when --header is used with a local server") {
    val result = testAddMcp().test("ksrc --header A=1 -- npx -y ksrc-mcp")

    result.statusCode shouldBe 1
    result.output shouldContain "--header"
  }

  test("add-mcp fails with a usage error when --env has no '='") {
    val result = testAddMcp().test("ksrc --env FOO -- npx -y ksrc-mcp")

    result.statusCode shouldBe 1
  }

  test("add-mcp fails with a usage error when --timeoutSeconds is not positive") {
    val result = testAddMcp().test("docs --url https://mcp.example.com/v1 --timeoutSeconds 0")

    result.statusCode shouldBe 1
  }

  test("add-mcp reports a Failure result as a usage error") {
    val result = testAddMcp(result = AddMcpResult.Failure("boom")).test("ksrc -- npx -y ksrc-mcp")

    result.statusCode shouldBe 1
    result.output shouldContain "boom"
  }
}
