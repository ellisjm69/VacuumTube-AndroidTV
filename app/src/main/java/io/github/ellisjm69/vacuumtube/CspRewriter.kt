package io.github.ellisjm69.vacuumtube

/**
 * Rewrites www.youtube.com's Content-Security-Policy the way upstream's Electron main
 * process does (src/index.js, onHeadersReceived):
 *
 *  - removes `require-trusted-types-for 'script'` (YouTube's bot check uses eval)
 *  - style-src: drops nonces, adds 'unsafe-inline' data: *  (injected <style> elements)
 *  - font-src: adds * data:
 *  - connect-src: adds sponsor.ajay.app returnyoutubedislikeapi.com data:
 *  - img-src: adds dearrow-thumb.ajay.app data:
 *
 * Like upstream, each directive is patched at its first occurrence in each header value.
 * YouTube currently sends the trusted-types requirement as its own header, which is left
 * empty after the rewrite, so empty policies are dropped. The remaining policies are joined
 * with ", " because WebResourceResponse can hold only one value per header name, and a
 * comma-separated CSP header is equivalent to several headers.
 */
object CspRewriter {
    private val trustedTypes = Regex("""require-trusted-types-for\s+'script';?\s*""")
    private val styleSrc = Regex("""style-src\s([^;]*)""")
    private val fontSrc = Regex("""font-src\s([^;]*)""")
    private val connectSrc = Regex("""connect-src\s([^;]*)""")
    private val imgSrc = Regex("""img-src\s([^;]*)""")
    private val nonce = Regex("""'nonce-[^']*'""")

    fun rewritePolicy(header: String): String {
        var policy = trustedTypes.replace(header, "")

        policy = replaceFirstDirective(policy, styleSrc) { existing ->
            val withoutNonces = nonce.replace(existing, "").trim()
            "style-src $withoutNonces 'unsafe-inline' data: *"
        }
        policy = replaceFirstDirective(policy, fontSrc) { existing -> "font-src $existing * data:" }
        policy = replaceFirstDirective(policy, connectSrc) { existing ->
            "connect-src $existing sponsor.ajay.app returnyoutubedislikeapi.com data:"
        }
        policy = replaceFirstDirective(policy, imgSrc) { existing -> "img-src $existing dearrow-thumb.ajay.app data:" }

        return policy
    }

    /** Rewrites every CSP header value and joins what is left into one header value, or null if nothing is. */
    fun rewrite(headers: List<String>): String? {
        val policies = headers.map(::rewritePolicy)
            .flatMap { it.split(',') }
            .map { it.trim().trimEnd(';').trim() }
            .filter { it.isNotEmpty() }

        return if (policies.isEmpty()) null else policies.joinToString(", ")
    }

    // literal replacement: the directive's sources may contain '$'
    private inline fun replaceFirstDirective(policy: String, pattern: Regex, update: (String) -> String): String {
        val match = pattern.find(policy) ?: return policy
        return policy.replaceRange(match.range, update(match.groupValues[1]))
    }
}
