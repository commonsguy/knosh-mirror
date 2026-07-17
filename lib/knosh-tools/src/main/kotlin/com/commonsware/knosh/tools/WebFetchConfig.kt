package com.commonsware.knosh.tools

import kotlinx.serialization.Serializable

/**
 * SSRF egress policy for the `web-fetch` tool, surfaced through [com.commonsware.knosh.agents.KnoshConfig.webFetch].
 *
 * @property allowedHosts the hosts the `web-fetch` tool may reach, matched case-insensitively against the request URL's
 *   host. An empty list (the default) allows any host, subject to [allowInternalHosts]; a non-empty list refuses any
 *   host not present in it
 * @property allowInternalHosts when `false` (the default), a request that resolves to a loopback, link-local,
 *   site-local, any-local, multicast, or IPv6 unique-local address is refused. Set to `true` to allow an agent to
 *   deliberately reach an internal resource; [allowedHosts], if non-empty, still applies
 */
@Serializable
public data class WebFetchConfig(val allowedHosts: List<String> = emptyList(), val allowInternalHosts: Boolean = false)
