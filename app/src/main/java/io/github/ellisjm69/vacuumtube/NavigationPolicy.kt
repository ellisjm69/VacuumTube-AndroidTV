package io.github.ellisjm69.vacuumtube

import java.net.URI

/**
 * Which navigations the WebView may make. Only YouTube and Google hosts (googleHosts in
 * upstream ua.js) are allowed, over https (or http, which those hosts upgrade). Frames may
 * also use about:, data: and blob: documents. Everything else, including intent: and market:
 * links, is refused.
 */
class NavigationPolicy(private val identity: Identity) {
    fun allows(url: String, isMainFrame: Boolean): Boolean {
        val uri = try {
            URI(url)
        } catch (_: Exception) {
            return false
        }

        return when (uri.scheme?.lowercase()) {
            "https", "http" -> identity.isGoogleHost(uri.host)
            "about", "data", "blob" -> !isMainFrame || url == "about:blank"
            else -> false
        }
    }

    companion object {
        const val YOUTUBE_HOST = "www.youtube.com"
        const val YOUTUBE_TV_URL = "https://www.youtube.com/tv"
        const val YOUTUBE_ORIGIN = "https://www.youtube.com"

        /** Hosts whose requests are dropped, as upstream does: YouTube's CSP report endpoint. */
        val BLOCKED_HOSTS = setOf("csp.withgoogle.com")
    }
}
