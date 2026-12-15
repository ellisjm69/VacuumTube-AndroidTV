// display geometry from native (MainActivity.displayInfo()):
//   viewWidthPx/viewHeightPx   - the WebView's size in physical (surface) pixels
//   density                    - Android's density (CSS px per surface px, before page scale)
//   cssWidth/cssHeight         - the CSS viewport we lay leanback out in (1920 x 1920*h/w)
//   physicalWidth/Height       - the display *mode* in physical pixels (e.g. 3840x2160 on a 4K
//                                TV even when apps render to a 1920x1080 surface)

const bridge = require('../bridge')

let cached = null;

function info() {
    if (cached) return cached;

    let value = null;
    try {
        value = bridge.sendSync('vt:display-info')
    } catch (err) {
        console.error('[vt-android] display info unavailable', err)
    }

    cached = {
        viewWidthPx: 1920,
        viewHeightPx: 1080,
        density: 1,
        cssWidth: 1920,
        cssHeight: 1080,
        physicalWidth: 0,
        physicalHeight: 0,
        ...(value || {})
    }

    return cached;
}

//CSS px -> surface px, which is what devicePixelRatio means once the page is zoomed to fit
function effectivePixelRatio() {
    const { viewWidthPx, cssWidth } = info()
    return viewWidthPx > 0 && cssWidth > 0 ? viewWidthPx / cssWidth : 1;
}

//used by the patched h5vcc getMaxResolution() (transforms.mjs) instead of window.screen,
//which reports CSS pixels and would cap playback at the CSS size
function physicalScreen() {
    const { physicalWidth, physicalHeight, viewWidthPx, viewHeightPx } = info()

    if (physicalWidth > 0 && physicalHeight > 0) return { width: physicalWidth, height: physicalHeight };
    if (viewWidthPx > 0 && viewHeightPx > 0) return { width: viewWidthPx, height: viewHeightPx };

    return { width: window.screen.width, height: window.screen.height };
}

module.exports = {
    info,
    effectivePixelRatio,
    physicalScreen
}
