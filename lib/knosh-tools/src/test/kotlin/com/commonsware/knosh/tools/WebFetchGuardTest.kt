package com.commonsware.knosh.tools

import de.infix.testBalloon.framework.core.testSuite
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.string.shouldContain
import java.net.InetAddress
import java.net.UnknownHostException

private val PUBLIC_ADDRESS = InetAddress.getByAddress(byteArrayOf(93.toByte(), 184.toByte(), 216.toByte(), 34))
private val LOOPBACK_ADDRESS = InetAddress.getByAddress(byteArrayOf(127, 0, 0, 1))
private val LINK_LOCAL_METADATA_ADDRESS =
  InetAddress.getByAddress(byteArrayOf(169.toByte(), 254.toByte(), 169.toByte(), 254.toByte()))
private val SITE_LOCAL_ADDRESS = InetAddress.getByAddress(byteArrayOf(10, 0, 0, 1))
private val IPV6_ULA_ADDRESS =
  InetAddress.getByAddress(byteArrayOf(0xfd.toByte(), 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 1))

val WebFetchGuardTest by testSuite {
  fun guard(
    allowedHosts: Set<String> = emptySet(),
    allowInternalHosts: Boolean = false,
    resolve: (String) -> Array<InetAddress> = { arrayOf(PUBLIC_ADDRESS) },
  ) = WebFetchGuard(allowedHosts, allowInternalHosts, resolve)

  // ── Allowlist ────────────────────────────────────────────────────────────

  test("empty allowlist allows any public host") {
    val result = guard(allowedHosts = emptySet()).check("https://example.com")

    result.shouldBeNull()
  }

  test("non-empty allowlist refuses an off-list host") {
    val result = guard(allowedHosts = setOf("allowed.example.com")).check("https://evil.example.com")

    result.shouldNotBeNull()
    result shouldContain "Error: host 'evil.example.com' is not in the configured web-fetch allowlist"
  }

  test("non-empty allowlist allows an on-list host case-insensitively") {
    val result = guard(allowedHosts = setOf("allowed.example.com")).check("https://Allowed.Example.COM")

    result.shouldBeNull()
  }

  // ── Internal-address block ──────────────────────────────────────────────

  test("a loopback resolution is refused when allowInternalHosts is false") {
    val result = guard(resolve = { arrayOf(LOOPBACK_ADDRESS) }).check("https://internal.example.com")

    result.shouldNotBeNull()
    result shouldContain "Error: host 'internal.example.com' resolves to a disallowed internal address"
  }

  test("a link-local (cloud-metadata) resolution is refused when allowInternalHosts is false") {
    val result = guard(resolve = { arrayOf(LINK_LOCAL_METADATA_ADDRESS) }).check("http://169.254.169.254/latest")

    result.shouldNotBeNull()
    result shouldContain "Error: host '169.254.169.254' resolves to a disallowed internal address"
    result shouldContain "169.254.169.254"
  }

  test("a site-local resolution is refused when allowInternalHosts is false") {
    val result = guard(resolve = { arrayOf(SITE_LOCAL_ADDRESS) }).check("https://intranet.example.com")

    result.shouldNotBeNull()
    result shouldContain "Error: host 'intranet.example.com' resolves to a disallowed internal address"
  }

  test("an IPv6 unique-local literal is refused when allowInternalHosts is false") {
    val result = guard(resolve = { arrayOf(IPV6_ULA_ADDRESS) }).check("http://[fd00::1]/")

    result.shouldNotBeNull()
    result shouldContain "resolves to a disallowed internal address"
  }

  test("an internal resolution is allowed when allowInternalHosts is true, but the allowlist still applies") {
    val internalGuard =
      guard(
        allowedHosts = setOf("intranet.example.com"),
        allowInternalHosts = true,
        resolve = { arrayOf(SITE_LOCAL_ADDRESS) },
      )
    val allowed = internalGuard.check("https://intranet.example.com")
    val stillRefused = internalGuard.check("https://other.example.com")

    allowed.shouldBeNull()
    stillRefused.shouldNotBeNull()
    stillRefused shouldContain "is not in the configured web-fetch allowlist"
  }

  // ── Resolution failure ───────────────────────────────────────────────────

  test("an unresolvable host is refused") {
    val result =
      guard(resolve = { throw UnknownHostException("no such host") }).check("https://does-not-resolve.example.com")

    result.shouldNotBeNull()
    result shouldContain "Error: could not resolve host 'does-not-resolve.example.com'"
  }
}
