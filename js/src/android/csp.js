// what to do when the document's CSP could not be rewritten natively.
//
// Normally native serves https://www.youtube.com/tv itself (DocumentInterceptor.kt) and
// rewrites the CSP header the way upstream's Electron main process does. If that fell
// back to a normal WebView load, the page keeps YouTube's CSP:
//   - style-src is nonce-based, so the <style> elements util/css.js inserts would be
//     dropped. applyStyleNonce() (called from a transform of util/css.js) copies the page's
//     own style nonce onto them, which the CSP allows.
//   - require-trusted-types-for 'script' would make YouTube's eval-based bot check fail.
//     A pass-through default policy restores what upstream gets by deleting the directive.
//   - connect-src doesn't list SponsorBlock / Return YouTube Dislike, so their fetches are
//     routed through native instead (vt:fetch).
//   - img-src doesn't list dearrow-thumb.ajay.app, so DeArrow thumbnails won't load. No
//     fallback for that one.

const bridge = require('../bridge')

const ROUTED_HOSTS = new Set([ 'sponsor.ajay.app', 'returnyoutubedislikeapi.com' ])

let patched = null;
let styleNonce = null;

function cspPatched() {
    if (patched === null) {
        try {
            patched = !!bridge.sendSync('vt:csp-status')
        } catch {
            patched = false;
        }
    }

    return patched;
}

function findStyleNonce() {
    if (styleNonce) return styleNonce;

    //browsers hide the nonce attribute's value after parsing, but keep it in .nonce
    for (const node of document.querySelectorAll('style[nonce], link[rel="stylesheet"][nonce]')) {
        if (node.nonce) {
            styleNonce = node.nonce;
            break;
        }
    }

    return styleNonce;
}

function applyStyleNonce(style) {
    try {
        const nonce = findStyleNonce()
        if (nonce) style.nonce = nonce;
    } catch (err) {
        console.error('[vt-android] could not apply style nonce', err)
    }
}

function installTrustedTypesPolicy() {
    const tt = window.trustedTypes;
    if (!tt?.createPolicy || tt.defaultPolicy) return;

    try {
        tt.createPolicy('default', {
            createHTML: (value) => value,
            createScript: (value) => value,
            createScriptURL: (value) => value
        })
    } catch (err) {
        console.error('[vt-android] could not create a default Trusted Types policy', err)
    }
}

function isRequest(input) {
    return typeof Request !== 'undefined' && input instanceof Request;
}

function requestUrl(input) {
    try {
        return new URL(isRequest(input) ? input.url : String(input), location.href);
    } catch {
        return null;
    }
}

function installFetchRouting() {
    const originalFetch = window.fetch;

    window.fetch = function (input, init) {
        const url = requestUrl(input)
        const method = String(init?.method || (isRequest(input) ? input.method : 'GET')).toUpperCase()

        if (!url || url.protocol !== 'https:' || !ROUTED_HOSTS.has(url.hostname) || method !== 'GET') {
            return originalFetch.apply(this, arguments);
        }

        const signal = init?.signal || (isRequest(input) ? input.signal : undefined)

        return new Promise((resolve, reject) => {
            if (signal?.aborted) return reject(signal.reason);

            const onAbort = () => reject(signal.reason ?? new DOMException('The operation was aborted.', 'AbortError'))
            signal?.addEventListener('abort', onAbort, { once: true })

            bridge.invoke('vt:fetch', [ url.href ]).then((res) => {
                signal?.removeEventListener('abort', onAbort)

                const nullBody = res.status === 204 || res.status === 205 || res.status === 304;
                resolve(new Response(nullBody ? null : res.body, {
                    status: res.status,
                    statusText: res.statusText || '',
                    headers: res.headers || {}
                }))
            }, (err) => {
                signal?.removeEventListener('abort', onAbort)
                console.error('[vt-android] routed fetch failed', url.href, err)
                reject(new TypeError('Failed to fetch'))
            })
        });
    }
}

function installFallbacks() {
    if (cspPatched()) return;

    console.warn('[vt-android] the document CSP was not rewritten natively, enabling fallbacks (see csp.js)')
    installTrustedTypesPolicy()
    installFetchRouting()
}

module.exports = {
    cspPatched,
    applyStyleNonce,
    installFallbacks
}
