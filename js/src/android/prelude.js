// Android-specific setup that runs at document start, before the upstream modules.

const bridge = require('../bridge')
const display = require('./display')
const csp = require('./csp')

//---- viewport ---------------------------------------------------------------
//
// Leanback is laid out for a 1920x1080 CSS viewport. A 1080p Android TV is usually
// 960x540 dp at density 2, so by default the WebView would give leanback a 960x540
// CSS viewport and it would lay out like a 540p screen.
//
// We ask for a 1920 CSS px wide layout viewport with a viewport meta tag. With
// useWideViewPort + loadWithOverviewMode (and a matching setInitialScale) the WebView
// zooms the page out to fit, so on a 1920x1080 surface 1 CSS px = 1 surface px.
// Chromium rasterizes at the final page scale, so text and images stay sharp (unlike a
// CSS transform or a bitmap scale), and since the meta is in place before leanback's
// first layout there is no relayout. See README "Viewport and scaling".

function installViewport(info) {
    const content = `width=${info.cssWidth}, user-scalable=no`

    const enforce = (meta) => {
        if (meta.getAttribute('content') !== content) meta.setAttribute('content', content)
    }

    const insert = () => {
        const meta = document.createElement('meta')
        meta.name = 'viewport'
        meta.id = 'vt-viewport'
        meta.content = content;
        document.documentElement.prepend(meta)
    }

    if (document.documentElement) {
        insert()
    } else {
        new MutationObserver((records, observer) => {
            if (!document.documentElement) return;
            observer.disconnect()
            insert()
        }).observe(document, { childList: true })
    }

    //the last viewport meta wins, so any the page adds is made to agree with ours
    new MutationObserver((records) => {
        for (const record of records) {
            for (const node of record.addedNodes) {
                if (node.nodeType !== 1) continue;
                if (node.matches?.('meta[name="viewport" i]')) enforce(node)
                node.querySelectorAll?.('meta[name="viewport" i]').forEach(enforce)
            }
        }
    }).observe(document, { childList: true, subtree: true })
}

//window.screen reports Android's dp-based CSS size (960x540 on a typical 1080p TV).
//Cobalt reports the window size in CSS px, so report the CSS viewport we lay out in.
//devicePixelRatio is made to mean CSS px -> surface px after the page is zoomed to fit
//(1 on a 1920x1080 surface, 2 on a 3840x2160 one), which is also what Cobalt reports.
function installScreenOverrides(info) {
    const define = (target, property, get) => {
        try {
            Object.defineProperty(target, property, { get, configurable: true, enumerable: true })
        } catch (err) {
            console.error(`[vt-android] could not override ${property}`, err)
        }
    }

    define(window.screen, 'width', () => info.cssWidth)
    define(window.screen, 'height', () => info.cssHeight)
    define(window.screen, 'availWidth', () => info.cssWidth)
    define(window.screen, 'availHeight', () => info.cssHeight)
    define(window, 'devicePixelRatio', () => display.effectivePixelRatio())
}

//---- exit -------------------------------------------------------------------

//h5vcc.system.exit() calls window.close(); on Android that finishes the activity
function installWindowClose() {
    window.close = () => bridge.send('vt:exit')
}

//---- keys from native -------------------------------------------------------

//keys WebView doesn't turn into DOM events leanback understands (media keys, colour keys...)
//are sent here by MainActivity with the keyCode Cobalt would use. They're dispatched the
//same way upstream's controller-support.js dispatches gamepad buttons, which leanback accepts.
function installNativeKeys() {
    bridge.on('vt:key', (event, { type, keyCode }) => {
        if (type !== 'keydown' && type !== 'keyup') return;

        const keyEvent = new Event(type)
        keyEvent.keyCode = keyCode;
        keyEvent.which = keyCode;
        document.dispatchEvent(keyEvent)
    })
}

//---- playback state (keep the screen on, pause when backgrounded) -------------

function playerElement() {
    return document.querySelector('.html5-video-player');
}

function isPlaying() {
    return [ ...document.querySelectorAll('video') ].some((video) => !video.paused && !video.ended);
}

function installPlaybackReporting() {
    let reported = null;
    let scheduled = false;

    const report = () => {
        scheduled = false;
        const playing = isPlaying()
        if (playing === reported) return;

        reported = playing;
        bridge.send('vt:playback-state', [ playing ])
    }

    const schedule = () => {
        if (scheduled) return;
        scheduled = true;
        setTimeout(report, 0)
    }

    for (const type of [ 'playing', 'play', 'pause', 'ended', 'emptied', 'abort', 'error' ]) {
        window.addEventListener(type, schedule, true) //media events don't bubble, but they do capture
    }

    //the activity went to the background: pause like the official app does
    bridge.on('vt:pause-media', () => {
        const player = playerElement()
        if (player?.pauseVideo) {
            try {
                player.pauseVideo()
                return;
            } catch {}
        }

        for (const video of document.querySelectorAll('video')) video.pause()
    })
}

//---- lifecycle ----------------------------------------------------------------

function installReadySignal() {
    const ready = () => {
        bridge.send('vt:ready')

        const info = display.info()
        console.info(`[vt-android] viewport ${window.innerWidth}x${window.innerHeight} css, ` +
            `expected ${info.cssWidth}x${info.cssHeight}; surface ${info.viewWidthPx}x${info.viewHeightPx}; ` +
            `density ${info.density}; page scale ${window.visualViewport?.scale}; ` +
            `display mode ${info.physicalWidth}x${info.physicalHeight}; csp rewritten: ${csp.cspPatched()}`)

        if (Math.abs(window.innerWidth - info.cssWidth) > 1) {
            console.warn('[vt-android] the CSS viewport is not the expected width; leanback will render at the wrong scale')
        }
    }

    if (document.readyState === 'loading') {
        document.addEventListener('DOMContentLoaded', ready, { once: true })
    } else {
        ready()
    }
}

//---- TV sizing for VacuumTube's own UI ------------------------------------------------

//through upstream's css helper, so it gets the same nonce handling and stays after YouTube's styles
function installTvStyles() {
    const css = require('../../../upstream/src/preload/util/css')
    css.inject('android-tv', require('./tv-overlay.css'))
}

function install() {
    const info = display.info()

    installViewport(info)
    installScreenOverrides(info)
    installWindowClose()
    csp.installFallbacks()
    installNativeKeys()
    installPlaybackReporting()
    installReadySignal()
    installTvStyles()
    require('./codecs').install()
}

module.exports = { install }
