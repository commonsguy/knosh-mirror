package com.commonsware.knosh.tools

import io.ktor.http.Url
import java.net.InetAddress
import java.net.UnknownHostException

private const val IPV6_ULA_PREFIX_MASK = 0xFE
private const val IPV6_ULA_PREFIX_VALUE = 0xFC
private const val BYTE_MASK = 0xFF

/**
 * SSRF egress guard for the `web-fetch` tool. Pure and DNS-injectable: [check] never touches the network directly,
 * delegating host resolution to [resolve] so tests can supply fixed addresses.
 *
 * Denials are returned as `"Error: …"` strings (matching [WebFetchTool]'s existing `checkResponse` return style) so
 * they flow through the same return path as other tool errors.
 *
 * @param allowedHosts the already-normalized (trimmed, lowercased, blank-filtered) set of hosts this guard allows; an
 *   empty set allows any host, subject to [allowInternalHosts]
 * @param allowInternalHosts when `false`, a request whose resolved address is loopback, link-local, site-local,
 *   any-local, multicast, or IPv6 unique-local is refused
 * @param resolve the host-resolution seam; defaults to [InetAddress.getAllByName]
 */
internal class WebFetchGuard(
  private val allowedHosts: Set<String>,
  private val allowInternalHosts: Boolean,
  private val resolve: (String) -> Array<InetAddress> = { InetAddress.getAllByName(it) },
) {
  /**
   * Checks whether [url] may be fetched under this guard's policy.
   *
   * Checks run in order: the host allowlist (cheap, no DNS), then host resolution, then — unless [allowInternalHosts]
   * is `true` — an internal-address check against every resolved address.
   *
   * @param url the URL to check
   * @return `null` when the URL is allowed, or an `"Error: …"` message describing why it was refused
   */
  fun check(url: String): String? {
    val host = Url(url).host.lowercase()
    val allowlistError = checkAllowlist(host)

    if (allowlistError != null) return allowlistError

    val addresses =
      try {
        resolve(host)
      } catch (e: UnknownHostException) {
        return "Error: could not resolve host '$host'"
      }

    return if (allowInternalHosts) null else checkInternalAddresses(host, addresses)
  }

  private fun checkAllowlist(host: String): String? =
    if (allowedHosts.isNotEmpty() && host !in allowedHosts) {
      "Error: host '$host' is not in the configured web-fetch allowlist"
    } else {
      null
    }

  private fun checkInternalAddresses(host: String, addresses: Array<InetAddress>): String? {
    val internalAddress = addresses.firstOrNull { it.isInternal() }

    return if (internalAddress != null) {
      "Error: host '$host' resolves to a disallowed internal address (${internalAddress.hostAddress})"
    } else {
      null
    }
  }

  internal companion object {
    /**
     * A permissive guard (empty allowlist, internal addresses allowed) used as the default for [WebFetchTool]
     * construction paths that specify no SSRF policy, so unconfigured callers and existing tests are unaffected.
     */
    val PERMISSIVE = WebFetchGuard(allowedHosts = emptySet(), allowInternalHosts = true)

    /**
     * Builds a [WebFetchGuard] from [config], normalizing (trimming, lowercasing, dropping blanks) its host entries.
     *
     * @param config the SSRF egress policy to build a guard from
     * @return a [WebFetchGuard] enforcing [config]'s policy
     */
    fun from(config: WebFetchConfig): WebFetchGuard =
      WebFetchGuard(
        allowedHosts = config.allowedHosts.map { it.trim().lowercase() }.filter { it.isNotEmpty() }.toSet(),
        allowInternalHosts = config.allowInternalHosts,
      )
  }
}

private fun InetAddress.isInternal(): Boolean =
  isLoopbackAddress ||
    isLinkLocalAddress ||
    isSiteLocalAddress ||
    isAnyLocalAddress ||
    isMulticastAddress ||
    isUniqueLocalIPv6()

private const val IPV6_ADDRESS_BYTES = 16

private fun InetAddress.isUniqueLocalIPv6(): Boolean {
  val bytes = address

  if (bytes.size != IPV6_ADDRESS_BYTES) return false

  val firstByte = bytes[0].toInt() and BYTE_MASK

  return (firstByte and IPV6_ULA_PREFIX_MASK) == IPV6_ULA_PREFIX_VALUE
}
