package io.github.ellisjm69.vacuumtube

import java.net.URI
import java.net.URLDecoder
import java.net.URLEncoder

/**
 * Port of normalizeDeeplink() in upstream src/index.js: the scheme is optional, and
 * youtu.be/<id>?t=.. becomes https://www.youtube.com/watch?v=<id>&t=..; anything else is
 * passed to Leanback (h5vcc.runtime.initialDeepLink / onDeepLink) unchanged.
 */
object Deeplinks {
    private val hasScheme = Regex("^[a-z]+://", RegexOption.IGNORE_CASE)

    fun normalize(deeplink: String): String {
        val uri = try {
            URI(if (hasScheme.containsMatchIn(deeplink)) deeplink else "https://$deeplink")
        } catch (_: Exception) {
            return deeplink
        }

        val host = uri.host?.lowercase() ?: return deeplink
        if (host != "youtu.be" && host != "www.youtu.be") return deeplink

        val videoId = uri.rawPath?.split('/')?.getOrNull(1)?.takeIf { it.isNotEmpty() } ?: return deeplink

        val params = mutableListOf("v" to decode(videoId))
        uri.rawQuery?.split('&')?.filter { it.isNotEmpty() }?.forEach { pair ->
            val key = decode(pair.substringBefore('='))
            val value = if (pair.contains('=')) decode(pair.substringAfter('=')) else ""
            if (key != "v") params += key to value
        }

        return "https://www.youtube.com/watch?" + params.joinToString("&") { (k, v) -> "${encode(k)}=${encode(v)}" }
    }

    private fun decode(value: String): String = URLDecoder.decode(value, "UTF-8")

    // URLSearchParams serialization: spaces become '+'
    private fun encode(value: String): String = URLEncoder.encode(value, "UTF-8")
}
