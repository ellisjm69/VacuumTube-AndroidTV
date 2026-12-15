// Smoke test: runs the built app/src/main/assets/preload.js in jsdom against a fake
// native bridge. It checks the shims, transforms and Android prelude, not leanback
// itself (that needs a real WebView on a TV). Run `npm run build` first.

import { test, after } from 'node:test'
import assert from 'node:assert/strict'
import fs from 'node:fs'
import path from 'node:path'
import { fileURLToPath } from 'node:url'
import { JSDOM, VirtualConsole } from 'jsdom'

const here = path.dirname(fileURLToPath(import.meta.url))
const bundle = fs.readFileSync(path.resolve(here, '../../app/src/main/assets/preload.js'), 'utf-8')
const configDefaults = JSON.parse(fs.readFileSync(path.resolve(here, '../../app/src/main/assets/config-defaults.json'), 'utf-8'))

const opened = []
after(() => {
    for (const close of opened) close()
})

const wait = (ms) => new Promise((resolve) => setTimeout(resolve, ms))

async function until(predicate, what, timeout = 3000) {
    const start = Date.now()
    while (!predicate()) {
        if (Date.now() - start > timeout) throw new Error(`timed out waiting for ${what}`);
        await wait(10)
    }
}

function boot({ url = 'https://www.youtube.com/tv', display = {}, cspPatched = true, config = {}, fetchImpl, deviceInfo = {} } = {}) {
    const errors = []
    const logs = []
    const virtualConsole = new VirtualConsole()
    virtualConsole.on('error', (...args) => errors.push(args.map(String).join(' ')))
    virtualConsole.on('warn', (...args) => logs.push(args.map(String).join(' ')))
    virtualConsole.on('info', (...args) => logs.push(args.map(String).join(' ')))
    virtualConsole.on('log', (...args) => logs.push(args.map(String).join(' ')))
    virtualConsole.on('jsdomError', (err) => errors.push(`jsdom: ${err.message}`))

    const dom = new JSDOM('<!DOCTYPE html><html><head><style nonce="page-style-nonce"></style></head><body></body></html>', {
        url,
        runScripts: 'outside-only',
        pretendToBeVisual: true,
        virtualConsole
    })

    const window = dom.window;
    const realClose = window.close.bind(window)
    opened.push(realClose)
    const sent = []
    const syncCalls = []
    let merged = { ...configDefaults.defaults, ...configDefaults.android, sponsorblock_uuid: 'test-uuid', ...config }

    const displayInfo = {
        viewWidthPx: 1920, viewHeightPx: 1080, density: 2,
        cssWidth: 1920, cssHeight: 1080,
        physicalWidth: 3840, physicalHeight: 2160,
        ...display
    }

    const handlers = {
        'get-config': () => merged,
        'set-config': (update) => (merged = { ...merged, ...update }),
        'get-deeplink': () => null,
        'can-auto-update': () => false,
        'vt:display-info': () => displayInfo,
        'vt:device-info': () => ({ deviceName: 'Living Room TV', arch: 'arm64', osRelease: '14', ...deviceInfo }),
        'vt:csp-status': () => cspPatched,
        'get-about-info': () => ({ status: 'unsupported', currentVersion: '2.1.3', platform: 'android', arch: 'arm64', installationType: 'sideload', canAutoUpdate: false, progress: null }),
        'vt:fetch': ([ url ]) => ({ status: 200, statusText: 'OK', headers: { 'content-type': 'application/json' }, body: JSON.stringify({ routed: url }) })
    }

    window.VacuumTubeAndroid = {
        sendSync(token, channel, argsJson) {
            assert.equal(token, 'test-token')
            syncCalls.push(channel)
            const args = JSON.parse(argsJson)
            if (!handlers[channel]) return JSON.stringify({ ok: false, error: `unknown channel ${channel}` });
            return JSON.stringify({ ok: true, value: handlers[channel](channel === 'set-config' ? args[0] : args) ?? null });
        },
        invoke(token, channel, argsJson, id) {
            assert.equal(token, 'test-token')
            const args = JSON.parse(argsJson)
            setTimeout(() => {
                const handler = handlers[channel]
                const result = handler ? { id, ok: true, value: handler(args) ?? null } : { id, ok: false, error: `unknown channel ${channel}` }
                window.__vtEmit('__vt:invoke-result', JSON.stringify([ result ]))
            }, 1)
        },
        send(token, channel, argsJson) {
            assert.equal(token, 'test-token')
            sent.push([ channel, JSON.parse(argsJson) ])
        }
    }

    //browser APIs jsdom lacks that modules touch at startup
    window.MediaSource = class { static isTypeSupported() { return true; } }
    window.matchMedia = () => ({ matches: false, addEventListener() {}, removeEventListener() {} })
    window.navigator.getGamepads = () => []
    window.fetch = fetchImpl ?? (async () => new Response('not routed'))
    window.Request = Request
    window.Headers = Headers
    window.Response = Response

    window.eval(`globalThis.__vtBoot = { token: "test-token" };\n${bundle}`)

    return { dom, window, sent, syncCalls, errors, logs, getConfig: () => merged }
}

function moduleFailures(errors) {
    return errors.filter((e) => e.includes('experienced failure'))
}

test('does nothing outside /tv', () => {
    const { window, syncCalls } = boot({ url: 'https://www.youtube.com/watch?v=x' })
    assert.equal(window.h5vcc, undefined)
    assert.deepEqual(syncCalls, [])
})

test('loads every module without failures and sets up h5vcc', async () => {
    const { window, errors } = boot()
    await wait(50)

    assert.deepEqual(moduleFailures(errors), [])
    assert.equal(typeof window.h5vcc, 'object')
    assert.equal(typeof window.h5vcc.dial.DialServer, 'function')
    assert.equal(window.h5vcc.runtime.initialDeepLink.startsWith('https://www.youtube.com/tv'), true)
})

test('getMaxResolution uses the physical display mode, and unlock_resolution still wins', () => {
    assert.equal(boot().window.h5vcc.system.getVideoContainerSizeOverride(), '3840x2160')
    assert.equal(boot({ display: { physicalWidth: 1920, physicalHeight: 1080 } }).window.h5vcc.system.getVideoContainerSizeOverride(), '1920x1080')
    assert.equal(boot({ config: { unlock_resolution: true } }).window.h5vcc.system.getVideoContainerSizeOverride(), '7680x4320')
})

test('viewport, screen and devicePixelRatio describe a 1920x1080 CSS viewport', () => {
    const { window } = boot({ display: { viewWidthPx: 3840, viewHeightPx: 2160, density: 4 } })
    const meta = window.document.querySelector('meta[name="viewport"]')

    assert.equal(meta.getAttribute('content'), 'width=1920, user-scalable=no')
    assert.equal(window.screen.width, 1920)
    assert.equal(window.screen.height, 1080)
    assert.equal(window.devicePixelRatio, 2)

    //a viewport meta added later by the page is overridden
    const theirs = window.document.createElement('meta')
    theirs.name = 'viewport'
    theirs.content = 'width=device-width'
    window.document.head.appendChild(theirs)
    return wait(5).then(() => assert.equal(theirs.getAttribute('content'), 'width=1920, user-scalable=no'))
})

test('window.close() asks native to exit', () => {
    const { window, sent } = boot()
    window.close()
    assert.deepEqual(sent.find(([ channel ]) => channel === 'vt:exit'), [ 'vt:exit', [] ])
})

test('keys from native are dispatched as leanback key events', () => {
    const { window } = boot()
    const seen = []
    window.document.addEventListener('keydown', (e) => seen.push(e.keyCode))
    window.__vtEmit('vt:key', JSON.stringify([ { type: 'keydown', keyCode: 179 } ]))
    assert.deepEqual(seen, [ 179 ])
})

test('settings overlay: desktop-only rows and empty sections are gone', async () => {
    const { window, errors } = boot()
    window.ytcfg = { data_: { HL: 'en', INNERTUBE_CLIENT_NAME: 'TVHTML5' } }

    await until(() => typeof window.vtOpenSettingsOverlay === 'function', 'settings overlay')
    window.vtOpenSettingsOverlay()
    await wait(50)

    const navIds = () => [ ...window.document.querySelectorAll('[data-nav-id]') ].map((n) => n.getAttribute('data-nav-id'))
    const tabs = navIds().filter((id) => id.startsWith('tab:'))

    assert.deepEqual(tabs, [ 'tab:general', 'tab:playback', 'tab:appearance', 'tab:advanced' ])

    //walk every category and collect its rows
    const rows = new Set()
    for (const tab of tabs) {
        window.document.querySelector(`[data-nav-id="${tab}"]`).click()
        await wait(30)
        navIds().forEach((id) => rows.add(id))
    }

    for (const stripped of [ 'fullscreen', 'no_window_decorations', 'keep_on_top', 'pause_on_blur', 'hardware_decoding', 'controller_support', 'touch_overlay', 'device_discoverability', 'userstyles', 'auto_update', 'wayland_hdr' ]) {
        assert.equal(rows.has(`row:${stripped}`), false, `${stripped} should not be shown`)
    }

    for (const kept of [ 'default_guest_mode', 'screensaver_enabled', 'adblock', 'sponsorblock', 'unlock_resolution', 'h264ify', 'hide_shorts', 'low_memory_mode', 'features_enabled' ]) {
        assert.equal(rows.has(`row:${kept}`), true, `${kept} should be shown`)
    }

    const tvStyle = window.document.getElementById('vt-android-tv')
    assert.ok(tvStyle?.textContent.includes('zoom: 1.4'), 'TV sizing for the overlay is injected')
    assert.equal(tvStyle.nonce, 'page-style-nonce')
    assert.equal(window.document.getElementById('vt-settings')?.nonce ?? window.document.querySelector('style#vt-settings').nonce, 'page-style-nonce')
    assert.deepEqual(moduleFailures(errors), [])
})

test('settings overlay: features page has no ultrawide toggle; about page renders', async () => {
    const { window } = boot({ config: { features_enabled: true } })
    const locale = JSON.parse(fs.readFileSync(path.resolve(here, '../../upstream/locale/en.json'), 'utf-8')).settings
    window.ytcfg = { data_: { HL: 'en', INNERTUBE_CLIENT_NAME: 'TVHTML5' } }
    await until(() => typeof window.vtOpenSettingsOverlay === 'function', 'settings overlay')
    window.vtOpenSettingsOverlay()
    await wait(150) //the overlay ignores input for 100ms after opening

    const root = window.document.getElementById('vt-settings-overlay-root')
    const click = async (navId) => {
        const node = window.document.querySelector(`[data-nav-id="${navId}"]`)
        assert.ok(node, `${navId} exists`)
        node.click()
        await wait(50)
    }

    await click('tab:advanced')
    await click('row:link-features') //shown under the toggle while it's on
    assert.ok(root.textContent.includes(locale.features.settings.music_mode.title), 'features page opened')
    assert.equal(root.textContent.includes(locale.features.settings.ultrawide.title), false)

    await click('about')
    assert.ok(root.textContent.includes('Android TV'), 'about page shows the Android platform label')
    assert.ok(root.querySelector('img.vt-view-icon')?.getAttribute('src').startsWith('data:image/png;base64,iVBOR'), 'icon read from the virtual fs')
})

test('toggling a setting goes through set-config and the page sees config-update', async () => {
    const { window, getConfig } = boot()
    window.ytcfg = { data_: { HL: 'en', INNERTUBE_CLIENT_NAME: 'TVHTML5' } }
    await until(() => typeof window.vtOpenSettingsOverlay === 'function', 'settings overlay')
    window.vtOpenSettingsOverlay()
    await wait(150)

    window.document.querySelector('[data-nav-id="tab:playback"]').click()
    await wait(30)
    assert.equal(getConfig().adblock, true)
    window.document.querySelector('[data-nav-id="row:adblock"]').click()
    await wait(30)
    assert.equal(getConfig().adblock, false)

    //native pushes config-update after each set; the overlay re-renders from it
    window.__vtEmit('config-update', JSON.stringify([ getConfig() ]))
    await wait(30)
    assert.equal(window.document.querySelector('[data-nav-id="row:adblock"] .vt-toggle').classList.contains('vt-toggle-on'), false)
})

test('CSP not rewritten: sponsorblock/RYD fetches are routed through native', async () => {
    const { window } = boot({ cspPatched: false })
    const res = await window.fetch('https://returnyoutubedislikeapi.com/Votes?videoId=abc')
    assert.equal(res.status, 200)
    assert.deepEqual(await res.json(), { routed: 'https://returnyoutubedislikeapi.com/Votes?videoId=abc' })
})

test('CSP rewritten: fetch is left alone', () => {
    const { window } = boot({ cspPatched: true })
    assert.equal(window.fetch.toString().includes('vt:fetch'), false)
})

test('innertube responses from fetch() go through the ad filters', async () => {
    const player = { videoDetails: { videoId: 'abc' }, adPlacements: [ { ad: 1 } ], playerAds: [ { ad: 2 } ], adSlots: [ { ad: 3 } ] }
    const browse = { items: [ { adSlotRenderer: {} }, { tileRenderer: { contentType: 'TILE_CONTENT_TYPE_VIDEO' } } ] }
    const json = { 'content-type': 'application/json; charset=UTF-8' }

    const { window } = boot({
        fetchImpl: async (input) => {
            const path = new URL(typeof input === 'string' ? input : input.url, 'https://www.youtube.com').pathname
            if (path === '/youtubei/v1/player') return new Response(JSON.stringify(player), { headers: json })
            if (path === '/youtubei/v1/browse') return new Response(JSON.stringify(browse), { headers: json })
            return new Response(JSON.stringify({ adPlacements: [ 1 ] }), { headers: json })
        }
    })

    const p = await (await window.fetch('/youtubei/v1/player?key=x', { method: 'POST' })).json()
    assert.equal(p.videoDetails.videoId, 'abc')
    assert.deepEqual([ p.adPlacements, p.playerAds, p.adSlots ], [ [], [], [] ])

    const b = await (await window.fetch(new Request('https://www.youtube.com/youtubei/v1/browse'))).json()
    assert.deepEqual(b.items, [ { tileRenderer: { contentType: 'TILE_CONTENT_TYPE_VIDEO' } } ], 'feed ad tile removed')

    const other = await (await window.fetch('https://example.com/youtubei/v1/player')).json()
    assert.deepEqual(other.adPlacements, [ { ad: 1 } ], 'other origins are untouched')
})

test('video codecs without a hardware decoder are not offered', () => {
    const { window } = boot({ deviceInfo: { hardwareDecoders: [ 'vp09', 'avc1' ] } })
    const mse = window.MediaSource
    assert.equal(mse.isTypeSupported('video/webm; codecs="av01.0.08M.08"'), false)
    assert.equal(mse.isTypeSupported('video/webm; codecs="vp09.00.40.08"'), true)
    assert.equal(mse.isTypeSupported('video/mp4; codecs="avc1.640028"'), true)

    const other = boot({ deviceInfo: { hardwareDecoders: [ 'avc1' ] } }).window
    assert.equal(other.MediaSource.isTypeSupported('video/webm; codecs="vp9"'), false)
    assert.equal(other.MediaSource.isTypeSupported('video/mp4; codecs="avc1.640028"'), true)

    const unknown = boot({ deviceInfo: { hardwareDecoders: null } }).window
    assert.equal(unknown.MediaSource.isTypeSupported('video/webm; codecs="av01.0.08M.08"'), true, 'no list: nothing filtered')
})
