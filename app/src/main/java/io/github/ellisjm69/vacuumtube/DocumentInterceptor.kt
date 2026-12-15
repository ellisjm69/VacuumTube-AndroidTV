package io.github.ellisjm69.vacuumtube

import android.util.Log
import android.webkit.CookieManager
import android.webkit.WebResourceResponse
import java.io.ByteArrayInputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale

/**
 * Serves https://www.youtube.com/tv with a rewritten Content-Security-Policy.
 *
 * Electron rewrites response headers in onHeadersReceived; WebView can't, so the document
 * request (and only that one) is fetched here with the same identity WebView would use, its
 * CSP is rewritten by [CspRewriter], and it's handed back as a WebResourceResponse.
 *
 *  - Cookies: sent from, and Set-Cookie stored back into, WebView's CookieManager, so the
 *    login session is shared both ways.
 *  - Redirects: WebResourceResponse can't express a 3xx, so redirects are followed here.
 *    If the final URL isn't the requested one, the document would end up with the wrong URL,
 *    so the interceptor gives up (cookies from the redirects are kept) and WebView loads it.
 *  - Any failure returns null, and WebView loads the page normally. The page then keeps
 *    YouTube's CSP and the preload enables its fallbacks (js/src/android/csp.js).
 *
 * [lastDocumentPatched] tells the page which of the two happened (the vt:csp-status channel).
 */
class DocumentInterceptor(
    private val identity: Identity,
    private val cookies: () -> CookieManager = { CookieManager.getInstance() },
) {
    @Volatile
    var lastDocumentPatched: Boolean = false
        private set

    fun matches(method: String, url: String): Boolean {
        if (!method.equals("GET", ignoreCase = true)) return false
        val parsed = try {
            URL(url)
        } catch (_: Exception) {
            return false
        }
        return parsed.protocol == "https" && parsed.host == NavigationPolicy.YOUTUBE_HOST && parsed.path == "/tv"
    }

    fun intercept(url: String, requestHeaders: Map<String, String>): WebResourceResponse? {
        return try {
            fetch(url, requestHeaders).also { lastDocumentPatched = it != null }
        } catch (e: Exception) {
            Log.w(TAG, "Serving $url with a rewritten CSP failed; letting WebView load it", e)
            lastDocumentPatched = false
            null
        }
    }

    private fun fetch(requestUrl: String, requestHeaders: Map<String, String>): WebResourceResponse? {
        val original = URL(requestUrl)
        var url = original

        repeat(MAX_REDIRECTS + 1) {
            val connection = (url.openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false
                useCaches = false
                connectTimeout = TIMEOUT_MS
                readTimeout = TIMEOUT_MS
            }

            try {
                applyRequestHeaders(connection, url, requestHeaders)

                val status = connection.responseCode
                storeCookies(url, connection.headerFields)

                if (status in 300..399 && status != 304) {
                    val location = connection.getHeaderField("Location") ?: error("redirect $status without Location")
                    val next = URL(url, location)
                    if (next.protocol != "https") error("redirect to ${next.protocol}")
                    url = next
                    return@repeat
                }

                if (!sameDocument(original, url)) {
                    Log.i(TAG, "$requestUrl redirected to $url; letting WebView load it so the document URL is right")
                    return null
                }

                if (status < 200 || status == 204 || status == 205 || status == 304) error("unexpected status $status")

                return buildResponse(connection, status)
            } finally {
                connection.disconnect()
            }
        }

        error("too many redirects")
    }

    private fun applyRequestHeaders(connection: HttpURLConnection, url: URL, requestHeaders: Map<String, String>) {
        for ((name, value) in requestHeaders) {
            val lower = name.lowercase(Locale.ROOT)
            if (lower in DROPPED_REQUEST_HEADERS || lower.startsWith("sec-ch-ua") || lower.startsWith("if-")) continue
            connection.setRequestProperty(name, value)
        }

        connection.setRequestProperty("User-Agent", identity.userAgent)
        if (identity.isGoogleHost(url.host)) {
            for ((name, value) in identity.clientHintHeaders) connection.setRequestProperty(name, value)
        }

        if (requestHeaders.keys.none { it.equals("Accept-Language", ignoreCase = true) }) {
            connection.setRequestProperty("Accept-Language", acceptLanguage())
        }

        cookies().getCookie(url.toString())?.takeIf { it.isNotEmpty() }?.let {
            connection.setRequestProperty("Cookie", it)
        }
        // Accept-Encoding is left to HttpURLConnection, which then decompresses gzip transparently
    }

    private fun storeCookies(url: URL, headerFields: Map<String?, List<String>>) {
        val manager = cookies()
        for ((name, values) in headerFields) {
            if (name == null || !name.equals("Set-Cookie", ignoreCase = true)) continue
            for (value in values) manager.setCookie(url.toString(), value)
        }
    }

    private fun buildResponse(connection: HttpURLConnection, status: Int): WebResourceResponse {
        val body = (if (status >= 400) connection.errorStream else connection.inputStream)?.use { it.readBytes() } ?: ByteArray(0)

        val grouped = linkedMapOf<String, MutableList<String>>()
        for ((name, values) in connection.headerFields) {
            if (name == null) continue // status line
            grouped.getOrPut(name.lowercase(Locale.ROOT)) { mutableListOf() } += values
        }

        val headers = linkedMapOf<String, String>()
        for ((name, values) in grouped) {
            if (name in DROPPED_RESPONSE_HEADERS) continue
            if (name == "content-security-policy") {
                CspRewriter.rewrite(values)?.let { headers[name] = it }
                continue
            }
            headers[name] = values.joinToString(", ")
        }

        val contentType = connection.contentType ?: "text/html; charset=utf-8"
        val mimeType = contentType.substringBefore(';').trim().ifEmpty { "text/html" }
        val charset = Regex("charset=\"?([^\";]+)", RegexOption.IGNORE_CASE).find(contentType)?.groupValues?.get(1) ?: "utf-8"
        val reason = connection.responseMessage?.takeIf { it.isNotBlank() } ?: if (status < 400) "OK" else "Error"

        return WebResourceResponse(mimeType, charset, status, reason, headers, ByteArrayInputStream(body))
    }

    private fun sameDocument(a: URL, b: URL): Boolean =
        a.protocol == b.protocol && a.host == b.host && a.path == b.path && (a.query ?: "") == (b.query ?: "")

    companion object {
        private const val TAG = "VT.Document"
        private const val MAX_REDIRECTS = 10
        private const val TIMEOUT_MS = 20_000

        private val DROPPED_REQUEST_HEADERS = setOf(
            "host", "content-length", "connection", "keep-alive", "transfer-encoding", "te", "upgrade",
            "accept-encoding", "cookie", "user-agent", "range", "x-requested-with",
        )

        // cookies were stored already; the body was decompressed; reporting is dropped
        // (upstream blocks csp.withgoogle.com and deletes the report-only CSP)
        private val DROPPED_RESPONSE_HEADERS = setOf(
            "set-cookie", "set-cookie2", "content-encoding", "content-length", "transfer-encoding",
            "connection", "keep-alive", "content-security-policy-report-only", "report-to",
            "reporting-endpoints", "nel",
        )

        /** "en-US,en;q=0.9" from the device's locales, the way Chromium formats it. */
        fun acceptLanguage(locales: List<Locale> = defaultLocales()): String {
            val tags = linkedSetOf<String>()
            for (locale in locales) {
                val tag = locale.toLanguageTag()
                if (tag.isNotEmpty() && tag != "und") tags += tag
                if (locale.language.isNotEmpty()) tags += locale.language
            }
            if (tags.isEmpty()) tags += "en"

            return tags.mapIndexed { i, tag ->
                if (i == 0) tag else "$tag;q=${"%.1f".format(Locale.ROOT, (10 - i).coerceAtLeast(1) / 10.0)}"
            }.joinToString(",")
        }

        private fun defaultLocales(): List<Locale> {
            val list = android.os.LocaleList.getDefault()
            return List(list.size()) { list[it] }
        }
    }
}
