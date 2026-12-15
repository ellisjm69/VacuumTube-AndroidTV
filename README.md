# VacuumTube for Android TV

A native Android TV / Google TV port of [VacuumTube](https://github.com/shy1132/VacuumTube).
Like the desktop app, it doesn't draw its own client. It runs YouTube's own TV interface
(Leanback, `https://www.youtube.com/tv`) in a fullscreen WebView, presents itself as a Cobalt
TV device, and injects VacuumTube's preload modules: adblock, SponsorBlock, DeArrow,
Return YouTube Dislike, the settings overlay and the rest.

The goal is that it looks and feels like the official YouTube TV app. Everything below about
viewport, input and identity serves that goal.

This is an unofficial port, not affiliated with VacuumTube or its author. All credit for
VacuumTube itself goes to [shy1132](https://github.com/shy1132) and its contributors.
Problems with this port should be reported here, not upstream.

> **Status:** tested on one device so far, a Chromecast with Google TV (4K model, Android 14,
> 1080p output). On it: sign-in, the home screen layout, ad blocking (feed and video),
> SponsorBlock, the Back button and remote media keys, and smooth 1080p playback all work.
> Not yet tested: other devices, 4K output, and much of
> [docs/ON_DEVICE_TESTING.md](docs/ON_DEVICE_TESTING.md) and
> [docs/VISUAL_ACCEPTANCE.md](docs/VISUAL_ACCEPTANCE.md).

## Built with AI

This port was entirely vibecoded: every line of code and documentation in it was written by
an AI (Claude, by Anthropic, working in Claude Code). The human side was the idea, the
requirements, and testing on a real TV. Only the vendored upstream code in `upstream/` was
written by people. Judge it by whether it works, and read the code before trusting it.

my claude sub ran out as i was fixing some bugs sorry guys

## Known issues

- **Inline previews stutter** on the Chromecast with Google TV: a video tile that starts
  playing while highlighted drops frames. Full-screen playback is smooth. Turning off
  *Previews* in YouTube's own settings avoids it.
- **4K output is untested.** The change that lets playback go above 1080p on a 4K TV
  (the h5vcc resolution patch) has only been run with 1080p output.
- **Only one device tested** (Chromecast with Google TV). Others (Shield, Google TV Streamer,
  TVs with Google TV built in, emulators) haven't been tried, and parts of
  [docs/ON_DEVICE_TESTING.md](docs/ON_DEVICE_TESTING.md) are still unchecked.
- **Visual differences from the official app**: 19 known ones, listed in
  [docs/VISUAL_ACCEPTANCE.md](docs/VISUAL_ACCEPTANCE.md).
- **No voice search or casting from a phone (DIAL)**; see [Not in v1](#not-in-v1).

## Build

You need Node.js 20+, JDK 17+ (built with 21), and the Android SDK with platform 37
(Android Studio, or set `sdk.dir` in `local.properties`).

```sh
# 1. bundle the preload JS from the vendored upstream into app/src/main/assets/
cd js
npm ci
npm test          # builds, then runs the bundle in jsdom against a fake native bridge
cd ..

# 2. build the APK
./gradlew assembleDebug          # app/build/outputs/apk/debug/app-debug.apk
./gradlew testDebugUnitTest      # Kotlin unit tests
```

`./gradlew assembleRelease` makes a minified APK. For sideloading it's signed with the debug
key; set up your own signing config before distributing it. Also change `applicationId` in
`app/build.gradle.kts` to your own id.

## Install

Download the APK from [Releases](https://github.com/ellisjm69/VacuumTube-AndroidTV/releases/latest)
and sideload it. Two common ways:

- **From a computer with adb.** On the TV, turn on Developer options (Settings → System →
  About → press OK on *Android TV OS build* 7 times), then Settings → System → Developer
  options → *Wireless debugging* (or *USB/Network debugging* on older devices). Then:

  ```sh
  adb pair <tv-ip>:<pairing-port>     # wireless debugging only; enter the code shown on the TV
  adb connect <tv-ip>:<port>
  adb install VacuumTube-AndroidTV-<version>.apk
  ```

- **On the TV.** Install a file manager or the *Downloader* app, allow it to install
  unknown apps, and open the APK's URL from there.

Releases are signed with the project's release key, so later releases install over earlier
ones. A build you made yourself (debug key) can't be updated by a release, or the other way
round: uninstall first (this signs you out and resets VacuumTube's settings).

## Sideload your own build

Turn on developer options and network (or USB) debugging on the TV, then:

```sh
adb connect <tv-ip>:5555
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb shell am start -n io.github.ellisjm69.vacuumtube/.MainActivity
```

Release builds are signed with the debug key unless you point the build at your own key:
`VT_KEYSTORE=/path/to/keystore.properties ./gradlew assembleRelease`, where the file sets
`storeFile`, `storePassword`, `keyAlias` and `keyPassword`. Keep it outside the repo.

VacuumTube then appears in the TV's app list (Leanback launcher), using the banner in
`app/src/main/res/drawable-xhdpi/banner.png`.

Useful while testing:

```sh
# open a video directly (same deeplink handling as desktop: youtu.be links are normalized)
adb shell am start -n io.github.ellisjm69.vacuumtube/.MainActivity -d "https://youtu.be/<video-id>"

# app logs, including page console errors and the viewport report (see below)
adb logcat -s VT VT.Bridge VT.Document VT.Console

# debug builds: inspect the page from desktop Chrome at chrome://inspect
```

## Repository layout

```
upstream/        VacuumTube, vendored unmodified (src/, locale/, assets/icon.*, LICENSE)
js/              the build that turns upstream's preload into one WebView script
  build.mjs        esbuild bundle + generated assets (config defaults, identity)
  modules.mjs      which preload modules ship, which are excluded and why
  transforms.mjs   build-time edits to upstream files (each asserts it still applies)
  src/bridge.js    JS side of the native bridge
  src/shims/       electron, fs/path/os (virtual fs), events, process, DIAL/controller stubs
  src/android/     prelude (viewport, keys, playback, exit), CSP fallbacks, settings filter
  test/            jsdom smoke tests of the built bundle
app/             the Android app (Kotlin)
tools/           launcher icon/banner generator
docs/            on-device test list and visual acceptance checklist
```

## Syncing upstream

```sh
js/scripts/sync-upstream.sh [git-ref]    # default: main; records the commit in upstream/.upstream-commit
cd js && npm test && cd .. && ./gradlew testDebugUnitTest assembleDebug
```

Upstream files are never edited here. The build fails loudly when a re-sync needs attention:

- a new or removed preload module that isn't listed in `js/modules.mjs` as kept or excluded,
- a transform whose target text moved (`js/transforms.mjs`),
- an excluded module pulled in through an import,
- a change to the user agent format in `src/ua.js` (it's ported by hand to `Identity.kt`),
- `src/config.js` no longer declaring `const defaults = {`.

The version constants in `ua.js`, the Google host list and the config defaults are read from
upstream at build time, so those follow re-syncs automatically. `CspRewriterTest` compares
the Kotlin CSP rewrite against upstream's own code; regenerate its fixture if upstream changes
that code (the command is in the test).

## How it works

**One WebView activity.** `MainActivity` is a single fullscreen activity, launched from
`LEANBACK_LAUNCHER`, with touchscreen not required and minSdk 24.

**Injection.** `js/` bundles the preload modules into one IIFE (`assets/preload.js`). Native
prefixes it with a per-process random token and registers it with
`WebViewCompat.addDocumentStartJavaScript`, restricted to `https://www.youtube.com`, so it
runs before any of the page's scripts, like an Electron preload. On WebViews without that
feature (older than 87), it's injected from `onPageStarted` instead. That can be too late for
the modules that patch the first XHR.

**Module loading.** Upstream's `src/preload/index.js` loads every file in `modules/` with
`fs.readdirSync`. The build replaces it with a static list (`js/modules.mjs`) that does the
same things: `xhrModifiers.block()` first, each module run in a try/catch, then `unblock()`.
Each module's `require` also has its own try/catch, so one module failing at load doesn't
stop the rest.

- Kept: adblock, sponsorblock, dearrow, return-youtube-dislike, block-continue-watching,
  hide-shorts, h264ify, remove-super-resolution, remaining-time, screensaver, guide-tabs,
  default-guest-mode, music-mode, settings, plus the small upstream helpers the spec didn't
  name: bedrock-networking (xhrModifiers depends on it), block-sign-in-popup, cast-label,
  css, disable-direct-sign-in, encryption-notice, leanback-settings (the "VacuumTube" entry
  in YouTube's settings, which is how a remote opens the overlay), low-memory-mode,
  media-capabilities, support-webp, speed-control and volume-control (keyboard-only).
- Excluded, each with its reason in `modules.mjs`: controller-support, mouse,
  touch-support, no-f11, pause-on-blur, fix-reloads, keybinds, fix-voice,
  voice-privacy-notice, ultrawide, userstyles; and the mac-permissions and userstyles
  settings pages.
- `h5vcc/dial/*` (node `dgram`/`http`) is replaced by inert stubs. `window.h5vcc` is kept,
  and `window.close` (which `h5vcc.system.exit()` calls) finishes the activity.
- `util/controller.js` is stubbed: Android already turns gamepad buttons into key events,
  so polling the Gamepad API as well would act on every press twice in the overlay.

**Shims.** `electron` (ipcRenderer.sendSync/invoke/send/on, shell.openExternal) goes through
the native bridge. `fs`/`path`/`os` read a virtual filesystem built at bundle time:
`locale/*.json`, every `style.css` under `src/preload`, and `assets/icon.png`, at their
upstream paths under `/app`. Each upstream file gets its own `__dirname`, so
`path.join(__dirname, ...)` works unchanged. There are also a small `events` and a
`process` with `platform` set to `'android'`, which also folds the platform checks at
build time.

**Settings overlay.** `schema.js` is wrapped at build time. These rows are stripped:
fullscreen, no_window_decorations, keep_on_top, pause_on_blur, hardware_decoding,
controller_support, touch_overlay, device_discoverability, userstyles, auto_update. So is
ultrawide_feature on the features page, since its module isn't shipped. Sections and
categories left empty or fully hidden are then dropped, which removes "Controls" entirely.
The about page gets status `unsupported`, platform `android` ("Android TV"),
`canAutoUpdate: false`.

**Native bridge** (`Bridge.kt`, exposed as `VacuumTubeAndroid`). Every call must carry the
token (only ever given to `https://www.youtube.com` documents), arrive while the top-level
page is on a YouTube/Google host, and use an allowlisted channel for its kind of call:

| kind | channels |
|---|---|
| sync | `get-config`, `set-config` (both return the full merged config), `get-deeplink`, `can-auto-update` (false), `vt:display-info`, `vt:device-info`, `vt:csp-status` |
| invoke | `get-about-info`, `check-for-updates`, `is-steam` (false), `is-focused`, `reload`, `open-project-page` / `open-release-page` / `open-update-download` (show the link in a toast; TVs usually have no browser), `download-update` / `install-update` / `set-fullscreen` / `set-on-top` (no-ops), `vt:open-external`, `vt:fetch` |
| send | `vt:exit`, `vt:ready`, `vt:playback-state` |

Native-to-JS events (`config-update`, `deeplink`, `vt:key`, `vt:pause-media`, and invoke
results) go through `evaluateJavascript` calling `window.__vtEmit(channel, argsJson)`.

**Config.** `ConfigStore.kt` ports `src/config.js`. The `defaults` object can't be required
outside Electron, so `build.mjs` evaluates `config.js` with stand-ins for its imports and
writes the defaults to `assets/config-defaults.json`. On Android, `device_discoverability`
defaults to false (no DIAL). Values the user changes are stored in SharedPreferences, the
`sponsorblock_uuid` is generated once, and `config-update` is pushed to the page after
every set.

## Viewport and scaling

Leanback is designed for a 1920×1080 CSS-pixel viewport. A 1080p Android TV is usually
960×540 dp at density 2, and WebView maps 1 CSS px to 1 dp, so by default Leanback would lay
itself out for a 540p screen.

**Chosen: a 1920 px wide layout viewport, zoomed to fit.** The prelude inserts
`<meta name="viewport" content="width=1920, user-scalable=no">` at document start and keeps
any viewport meta the page adds in agreement with it. The WebView has `useWideViewPort`,
`loadWithOverviewMode`, zoom disabled, and `setInitialScale` set to the exact fit (rounded
down; Chromium clamps it up to the page's minimum scale). The result:

- Leanback lays out once, at 1920×1080 CSS px. The meta is in place before its first layout,
  so there's no layout shift.
- Chromium rasterizes at the final page scale, so text and thumbnails are rendered at the
  surface's real resolution. Nothing is drawn small and then stretched, so there's no blur.
- On a 1920×1080 app surface, 1 CSS px is exactly 1 surface pixel. Most 4K Android TVs also
  give apps a 1920×1080 surface and scale it to the panel, as they do for the official app.
  If a device gives a 3840×2160 surface, the page scale doubles and the UI renders at 4K.

Rejected alternatives:

| option | why not |
|---|---|
| text zoom | scales text only; the layout stays at 960 px |
| `setInitialScale` alone | zooms an unchanged layout (WebView's default 980 px wide layout, or 960 dp); Leanback still lays out for the wrong size |
| CSS `zoom` on the root | Leanback measures with `getBoundingClientRect`, positions with viewport units and transforms, and sizes the video from window metrics; zoom puts those in different coordinate spaces, and `innerWidth` stays 960 |
| CSS `transform: scale` on the root | layout at 1920 inside a scaled box, but fixed-position elements, `vw`/`vh` and `innerWidth` still see 960; transformed layers can be rasterized at the pre-scale size and look blurred |
| running the activity at another density | WebView takes its device scale factor from the display, not from the activity's resources, so overriding `densityDpi` doesn't reliably change it; it also changes the native UI |

What the page sees (`js/src/android/prelude.js`):

| | value | how |
|---|---|---|
| `innerWidth` × `innerHeight` | 1920 × 1080 (height follows the view's aspect ratio) | from the layout viewport |
| `screen.width/height`, `availWidth/availHeight` | 1920 × 1080 | overridden: Android reports dp (960×540), Cobalt reports the window in CSS px |
| `devicePixelRatio` | surface px per CSS px: 1 on a 1080p surface, 2 on a 4K surface | overridden: Chromium would report the density (2), which stops being true once the page is zoomed |
| width/height/aspect-ratio media queries | 1920 × 1080 | from the layout viewport |
| `resolution` / `-webkit-device-pixel-ratio` media queries | still Android's density (e.g. 2dppx) | can't be changed from JS; a known difference |
| `h5vcc` max video resolution | the display mode in physical pixels (e.g. 3840×2160) | `getMaxResolution()` is patched to read `DisplayCompat.getMode`, which knows the real panel size on TVs that report the UI size; `unlock_resolution` still returns 7680×4320 |

On every load the prelude logs one line you can check with logcat, for example
`[vt-android] viewport 1920x1080 css, expected 1920x1080; surface 1920x1080; density 2; page scale 0.5; display mode 3840x2160; csp rewritten: true`.
It logs a warning if the CSS width isn't 1920.

**Overscan and safe areas.** The app draws edge to edge like Cobalt. Leanback lays out its
own title-safe margins, so no margin is added. System bars are hidden, and if a device shows
bars that can't be hidden, the content is padded around them rather than drawn underneath.

## Identity, CSP and network

**User agent.** This is the Cobalt-style string from `ua.js`, with brand `VacuumTube` and
device type `DESKTOP` (known to work). The device type is the one constant
`Identity.DEVICE_TYPE`, so you can try `ATV`. The OS section uses the Linux form upstream
sends (`X11; Linux aarch64`), with the device's ABI. Client hints are set with
`WebSettingsCompat.setUserAgentMetadata`: brand VacuumTube with the Cobalt version, and
platform `Starboard`.

**CSP.** Electron rewrites the CSP response header on www.youtube.com. WebView can't modify
response headers, so `DocumentInterceptor` intercepts only the document request for
`https://www.youtube.com/tv`, from the page or from YouTube's service worker. It fetches the
document itself with the same UA, client hints and request headers, and sends cookies from
`CookieManager` and stores `Set-Cookie` back. It rewrites the CSP the way upstream does
(`CspRewriter`, checked against upstream's own code on YouTube's real headers) and returns it
as a `WebResourceResponse`:

- `require-trusted-types-for 'script'` is removed (YouTube's bot check uses `eval`).
- `style-src` loses its nonces and gets `'unsafe-inline' data: *`.
- `font-src` gets `* data:`.
- `connect-src` gets SponsorBlock and Return YouTube Dislike.
- `img-src` gets DeArrow's thumbnail host.
- The report-only CSP and the `Report-To` / `Reporting-Endpoints` / `NEL` headers are dropped.
- Requests to `csp.withgoogle.com` are blocked, as upstream does.

Redirects are followed inside the fetch. If one ends at a different URL, or anything fails,
the interceptor returns null and WebView loads the page normally.

**Fallback.** If the document arrived with YouTube's original CSP (`vt:csp-status` is false),
the preload works around it. Its injected `<style>` elements get the page's own style nonce,
a pass-through Trusted Types default policy is created, and SponsorBlock/RYD requests are
routed through native (`vt:fetch`, sent with the generic `VacuumTube/<version>` UA as upstream
does). DeArrow thumbnails are the one thing with no fallback.

**Navigation** is allowed only to YouTube/Google hosts (`googleHosts` from `ua.js`). Frames
may also use about:/data:/blob:. Everything else, including `intent:` and `market:`, is refused.

## Input

| remote | what Leanback gets |
|---|---|
| D-pad, OK/Enter, digits | WebView's own trusted key events (arrows, Enter = 13) |
| Back (and gamepad B) | Escape (27), as on Cobalt. Leanback decides what it means, including showing its exit flow at the root, which calls `window.close()` and finishes the activity. Before Leanback has loaded, or on the error screen, Back exits directly; on a non-YouTube page (e.g. Google sign-in) it goes back in history. |
| play/pause, play, pause, stop, next, previous, fast-forward, rewind | Cobalt key codes 179, 250, 19, 178, 176, 177, 228, 227, dispatched the way upstream's controller support dispatches gamepad buttons |
| colour keys, captions, info, guide, channel up/down | Cobalt key codes (403–406, 460, 457, 458, 427/428) |
| gamepad A | OK |
| volume | handled by Android (system volume), as with the official app |
| mic / assistant | left to the system; voice search is out of scope |

The screen is kept on while a video plays. Leaving the app (Home, or another app on top)
pauses playback. `onShowCustomView` handles element fullscreen if Leanback ever requests it,
and WebView's grey default video poster is replaced with a transparent one.

## Not in v1

- **Voice search** with the remote's mic.
- **DIAL casting** from phones (WebView has no UDP sockets; it would need a native SSDP
  server). Linking with a TV code may work; it's untested.
- **Userstyles**, **auto-update**, and the desktop-only window/input settings.

## License

MIT. See [LICENSE](LICENSE) and [NOTICE.md](NOTICE.md). VacuumTube is by shy and
contributors (`upstream/LICENSE`).
