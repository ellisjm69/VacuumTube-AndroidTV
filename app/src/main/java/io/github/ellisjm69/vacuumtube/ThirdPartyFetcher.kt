package io.github.ellisjm69.vacuumtube

import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * GET requests to the SponsorBlock / DeArrow and Return YouTube Dislike APIs, made natively
 * for the page (vt:fetch) when the document's CSP couldn't be rewritten and its connect-src
 * would block them. Sent with the generic user agent, as upstream does for non-Google hosts.
 */
class ThirdPartyFetcher(private val identity: Identity) {
    fun fetch(url: String): JSONObject {
        val parsed = URL(url)
        require(parsed.protocol == "https" && parsed.host in ALLOWED_HOSTS) { "host not allowed: ${parsed.host}" }

        val connection = (parsed.openConnection() as HttpURLConnection).apply {
            instanceFollowRedirects = false
            connectTimeout = TIMEOUT_MS
            readTimeout = TIMEOUT_MS
            setRequestProperty("User-Agent", identity.genericUserAgent)
            setRequestProperty("Accept", "application/json")
        }

        try {
            val status = connection.responseCode
            val stream = if (status >= 400) connection.errorStream else connection.inputStream
            val bytes = stream?.use { it.readNBytesCompat(MAX_BODY_BYTES) } ?: ByteArray(0)

            val headers = JSONObject()
            connection.contentType?.let { headers.put("content-type", it) }

            return JSONObject()
                .put("status", status)
                .put("statusText", connection.responseMessage ?: "")
                .put("headers", headers)
                .put("body", String(bytes, Charsets.UTF_8))
        } finally {
            connection.disconnect()
        }
    }

    private fun java.io.InputStream.readNBytesCompat(limit: Int): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        while (out.size() < limit) {
            val read = read(buffer, 0, minOf(buffer.size, limit - out.size()))
            if (read < 0) break
            out.write(buffer, 0, read)
        }
        return out.toByteArray()
    }

    companion object {
        val ALLOWED_HOSTS = setOf("sponsor.ajay.app", "returnyoutubedislikeapi.com")
        private const val TIMEOUT_MS = 15_000
        private const val MAX_BODY_BYTES = 4 * 1024 * 1024
    }
}
