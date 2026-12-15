// Build-time edits to upstream preload files. Upstream files on disk are never changed.
//
// Every edit asserts that the text it expects is there exactly as many times as it
// expects, so a re-sync that changes one of these files fails the build instead of
// silently shipping an unpatched module.

import { EXCLUDED_SETTINGS_PAGES } from './modules.mjs'

function count(haystack, needle) {
    return haystack.split(needle).length - 1;
}

export function replaceOnce(src, find, replacement, label) {
    const found = count(src, find)
    if (found !== 1) {
        throw new Error(`[transform] ${label}: expected exactly 1 match of ${JSON.stringify(find)}, found ${found}`);
    }

    return src.replace(find, () => replacement);
}

function replaceRegexOnce(src, regex, replacement, label) {
    const matches = src.match(new RegExp(regex.source, regex.flags.includes('g') ? regex.flags : regex.flags + 'g'))
    if (!matches || matches.length !== 1) {
        throw new Error(`[transform] ${label}: expected exactly 1 match of ${regex}, found ${matches?.length ?? 0}`);
    }

    return src.replace(regex, replacement);
}

//keyed by path relative to upstream/src/preload
export const TRANSFORMS = {
    //window.h5vcc. getMaxResolution() reads window.screen, which is in CSS pixels (and which
    //the prelude sets to the 1920x1080 CSS viewport), so playback would be capped at 1080p on
    //a 4K TV. Feed it the display mode's physical pixels instead. The resolution ladder and
    //unlock_resolution handling stay upstream's.
    'modules/h5vcc/index.js': (src) => {
        const start = 'function getMaxResolution() {'
        const label = 'h5vcc getMaxResolution'

        if (count(src, start) !== 1) throw new Error(`[transform] ${label}: function not found`);

        const from = src.indexOf(start)
        const to = src.indexOf('\n}\n', from)
        if (to === -1) throw new Error(`[transform] ${label}: end of function not found`);

        const body = src.slice(from, to + 2)
        const uses = count(body, 'window.screen.')
        if (uses < 2) throw new Error(`[transform] ${label}: expected window.screen reads, found ${uses}`);

        const patched = body
            .replace(start, `${start}\n    const __vtScreen = require('vt-android/display').physicalScreen() //Android: physical display mode, not CSS pixels`)
            .replaceAll('window.screen.', '__vtScreen.')

        //unlock_resolution must still be honoured
        if (!src.includes('config.unlock_resolution ?')) throw new Error(`[transform] ${label}: unlock_resolution handling moved`);

        return src.slice(0, from) + patched + src.slice(to + 2);
    },

    //strip desktop-only rows, then drop sections/categories left empty or fully hidden
    'modules/settings/schema.js': (src) => {
        src = replaceOnce(src, 'module.exports = (locale) => [', 'const __vtUpstreamSchema = (locale) => [', 'settings schema export')
        return src + `\nmodule.exports = (locale) => require('vt-android/schema-filter').filterSchema(__vtUpstreamSchema(locale))\n`;
    },

    //the features page lists the ultrawide toggle, whose module is excluded
    'modules/settings/pages/features.js': (src) => {
        src = replaceOnce(src, 'module.exports = {', 'const __vtUpstreamPage = {', 'features page export')
        return src + `\nmodule.exports = require('vt-android/schema-filter').filterPage(__vtUpstreamPage)\n`;
    },

    //drop the mac-permissions and userstyles pages
    'modules/settings/pages/index.js': (src) => {
        for (const page of EXCLUDED_SETTINGS_PAGES) {
            src = replaceRegexOnce(src, new RegExp(`^[ \\t]*require\\('\\./${page}'\\),?[ \\t]*\\r?\\n`, 'm'), '', `settings page ${page}`)
        }

        return src;
    },

    //give injected <style> elements the page's style nonce, in case the CSP wasn't rewritten
    //upstream only filters innertube responses that arrive over XMLHttpRequest. YouTube TV now
    //fetches /player (which carries the ad schedule) with fetch(), so ads got through on device.
    //Export a way to run the same response modifiers on fetched text; vt-android/fetch-modifiers
    //uses it. The modifier list and the modifiers themselves stay upstream's.
    'util/xhrModifiers.js': (src) => replaceOnce(src,
        'module.exports = {\n    addResponseModifier,',
        `//Android: run the registered response modifiers on text that came from fetch()
async function applyResponseModifiers(url, text) {
    for (let modifier of responseModifiers) {
        try {
            let modified = await modifier(url, text)
            if (modified !== undefined) text = modified;
        } catch (err) {
            console.error('an xhr response modifier failed (fetch)', err)
        }
    }

    return text;
}

module.exports = {
    applyResponseModifiers,
    addResponseModifier,`,
        'xhrModifiers exports'),

    'util/css.js': (src) => {
        return replaceOnce(
            src,
            'style.textContent = text;',
            `style.textContent = text;\n    require('vt-android/csp').applyStyleNonce(style)`,
            'css injectStyle'
        );
    }
}
