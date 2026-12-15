// Which upstream preload modules ship on Android TV.
//
// Upstream's src/preload/index.js loads every entry of src/preload/modules with
// fs.readdirSync. Here the list is static. The build fails if upstream adds or
// removes a module that is in neither list, so a re-sync forces a decision.
//
// Order: alphabetical, which is the order readdirSync gives inside Electron's
// packaged app.asar (asar stores entries sorted).

export const KEEP = [
    'adblock',
    'bedrock-networking',       // flag that xhrModifiers depends on
    'block-continue-watching',
    'block-sign-in-popup',
    'cast-label',               // os.hostname() -> Android device name (see shims/os.js)
    'css',                      // upstream CSS patches (src/preload/style.css)
    'dearrow',
    'default-guest-mode',
    'disable-direct-sign-in',
    'encryption-notice',
    'guide-tabs',
    'h264ify',
    'h5vcc',                    // window.h5vcc; DIAL stubbed, getMaxResolution patched (transforms.mjs)
    'hide-shorts',
    'leanback-settings',        // the "VacuumTube" entry in YouTube's own settings opens the overlay
    'low-memory-mode',
    'media-capabilities',       // cobalt-style MediaSource.isTypeSupported
    'music-mode',
    'remaining-time',
    'remove-super-resolution',
    'return-youtube-dislike',
    'screensaver',
    'settings',                 // the VacuumTube settings overlay
    'speed-control',            // keyboard-only (p/a/d); inert with a remote, harmless with a keyboard
    'sponsorblock',
    'support-webp',
    'volume-control',           // keyboard-only (+/-/m), plus routing cast volume to its indicator
]

// Each exclusion was checked against the module's imports and behaviour.
export const EXCLUDE = {
    'controller-support': 'polls the Gamepad API and calls ipc is-steam; Android delivers gamepad buttons as key events (mapped natively)',
    'mouse': 'desktop mouse/wheel navigation; no pointer on a TV',
    'touch-support': 'on-screen touch overlay; the app declares touchscreen not required',
    'no-f11': 'blocks F11 for desktop fullscreen toggling',
    'pause-on-blur': 'listens to Electron window blur; it also swallows visibilitychange, which the Android lifecycle needs',
    'fix-reloads': 'works around the service worker skipping Electron preload; addDocumentStartJavaScript runs on every document anyway',
    'keybinds': 'desktop keyboard shortcuts (shift+enter long-press, etc.)',
    'fix-voice': 'microphone permission plumbing for desktop voice search; voice is out of scope',
    'voice-privacy-notice': 'adds a microphone-access settings entry; voice is out of scope',
    'ultrawide': 'stretches the UI for ultrawide monitors; TVs are 16:9',
    'userstyles': 'reads CSS files from the desktop userData folder; out of scope',
}

// Settings pages removed from settings/pages/index.js (see transforms.mjs).
export const EXCLUDED_SETTINGS_PAGES = [ 'mac-permissions', 'userstyles' ]

// Settings rows stripped from the overlay (schema.js and pages/features.js).
export const STRIPPED_SETTINGS_KEYS = [
    'fullscreen',
    'no_window_decorations',
    'keep_on_top',
    'pause_on_blur',
    'hardware_decoding',
    'controller_support',
    'touch_overlay',
    'device_discoverability',
    'userstyles',
    'auto_update',
    'ultrawide_feature',        // its module is excluded, so the toggle would do nothing
]

// Rows that only link to a page we removed.
export const STRIPPED_SETTINGS_PAGES = [ 'userstyles', 'mac_permissions' ]
