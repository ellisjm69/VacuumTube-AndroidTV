// Innertube responses fetched with fetch() get the same treatment upstream gives XHR ones.
//
// Upstream's adblock (and other modules) filter innertube JSON in two places:
//   - xhrModifiers response modifiers, which only see XMLHttpRequest responses
//   - a JSON.parse hook (jsonModifiers), which never sees Response.json(), because that
//     parses natively
// YouTube TV fetches /youtubei/v1/player with fetch() and reads it with .json(), so neither
// ran and video ads played. This wraps fetch for same-origin /youtubei/v1/ requests: the
// body goes through the XHR response modifiers, then through the hooked JSON.parse (so the
// JSON modifiers run), and the page gets a Response with the result.

function innertubeUrl(input) {
    try {
        const raw = typeof input === 'string' || input instanceof URL ? String(input) : input?.url
        if (!raw) return null;

        const url = new URL(raw, location.href)
        if (url.origin !== location.origin || !url.pathname.startsWith('/youtubei/v1/')) return null;

        return url;
    } catch {
        return null;
    }
}

function install(xhrModifiers) {
    const originalFetch = window.fetch;
    if (typeof originalFetch !== 'function') return;

    window.fetch = async function (input, init) {
        const url = innertubeUrl(input)
        const response = await originalFetch.call(this, input, init)
        if (!url) return response;

        try {
            const type = response.headers.get('content-type') || ''
            if (!type.includes('json') || response.status === 204) return response;

            let text = await response.clone().text()
            text = await xhrModifiers.applyResponseModifiers(url.href, text)
            text = JSON.stringify(JSON.parse(text)) //JSON.parse is upstream's hooked one

            const headers = new Headers(response.headers)
            headers.delete('content-length')
            headers.delete('content-encoding')

            const modified = new Response(text, { status: response.status, statusText: response.statusText, headers })
            Object.defineProperty(modified, 'url', { value: response.url })
            return modified;
        } catch (err) {
            console.error('[vt-android] fetch response modification failed', url.pathname, err)
            return response;
        }
    }
}

module.exports = { install }
