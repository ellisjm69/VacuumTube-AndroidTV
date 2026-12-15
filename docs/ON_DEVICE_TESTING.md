# What needs on-device testing

## What was verified, and how

- `npm test` in `js/` builds the bundle and runs it in jsdom against a fake native bridge.
  That covers: every kept module loads without errors; `h5vcc` is set up;
  `getMaxResolution` follows the physical display mode and `unlock_resolution` still wins;
  the viewport meta, `screen` and `devicePixelRatio` overrides; `window.close()` reaches
  native; native key events reach `document`; the settings overlay has the right tabs and
  rows, the features page has no ultrawide toggle, and the about page renders with the icon
  from the virtual fs; toggles go through `set-config`; injected styles get the page's
  nonce; the fetch fallback routes SponsorBlock/RYD through native.
- `./gradlew testDebugUnitTest` checks the pure Kotlin parts. The CSP rewrite matches
  upstream's own code on YouTube's real `/tv` headers (captured 2026-12-15). Also covered:
  the user agent string and client hints, Google host matching and the navigation policy,
  deeplink normalization, viewport math, key mapping, config storage, Accept-Language.
- `./gradlew assembleDebug assembleRelease lintDebug` succeed with AGP 9.5.3 / Gradle 9.9.4 /
  JDK 21; lint reports no errors.

**None of the following has been run on a TV or emulator.** In rough priority order:

## Must check first

1. **Leanback loads and accepts the client.** The app should land on the TV home screen,
   not a "browser not supported" page, a redirect to m.youtube.com, or a blank screen.
   If YouTube rejects it, try `Identity.DEVICE_TYPE = "ATV"`.
2. **Viewport.** The logcat `[vt-android] viewport ...` line reports 1920 CSS px wide with
   the expected page scale, and the UI fills the screen at the right size (see
   VISUAL_ACCEPTANCE.md). Check on 1080p and 4K, and after the TV changes display mode.
3. **The preload runs at document start.** `window.h5vcc` exists before Leanback reads it,
   and adblock affects the first feed request. Look for `module ... experienced failure`
   in `adb logcat -s VT.Console`.
4. **CSP interception** (`csp rewritten: true` in the viewport line):
   - WebView honours the CSP header of an intercepted main-frame response. Check in
     DevTools that the page's CSP has no `require-trusted-types-for` and that `style-src`
     has `'unsafe-inline'`.
   - **Login survives.** Sign in with a TV code, force-stop the app, reopen it: still
     signed in. Switch accounts and use guest mode. This exercises cookie forwarding both
     ways in `DocumentInterceptor`.
   - **Redirects.** Watch for `redirected to ... letting WebView load it` in
     `adb logcat -s VT.Document`. That's expected occasionally (consent or region
     redirects), but if it happens on every launch the CSP is never rewritten.
   - **Service worker.** After a few launches, YouTube's service worker may serve `/tv`.
     Check that `csp rewritten` stays true. If it flips to false, check that the fallback
     works (VISUAL_ACCEPTANCE.md, "CSP fallback").
   - If any of this proves fragile, the fallback path (`vt:fetch` through native, page
     nonce on styles, Trusted Types default policy) is already there and turns on by itself.
5. **Remote keys.** D-pad and OK move and select. Back acts as Back everywhere and exits
   from home through Leanback's flow. Check this on an **Android 13+ device**: predictive
   back is opted out in the manifest, with an `OnBackPressedCallback` fallback.
6. **Media keys arrive.** Play/pause, ff/rew, next/previous on the remote (and on a
   Bluetooth/HDMI-CEC remote, which reach the app differently) control playback. If they
   don't, check that they reach `MainActivity.dispatchKeyEvent`: a MediaSession owned by
   another app can take them. Also check that Leanback accepts the synthetic Cobalt key
   codes (179 and so on) for media keys, as it does for upstream's gamepad codes.

## Playback, per chipset

7. **Resolution.** On a 4K TV the quality menu offers 2160p, and stats for nerds shows it
   playing. `getMaxResolution` uses `DisplayCompat`'s physical mode. Compare that with
   what the TV reports in the logcat line.
8. **Codecs.** VP9 and AV1 where the chipset has them; with h264ify on, only H.264.
   60 fps playback is smooth.
9. **DRM.** Protected content (YouTube Movies / Primetime, some music) plays: Widevine
   through `RESOURCE_PROTECTED_MEDIA_ID`, granted to youtube.com only. Note the security
   level (L1/L3), which caps quality.
10. **HDR**, on an HDR TV: whether `(dynamic-range: high)` matches in WebView, and whether
    HDR videos play as HDR.
11. **Audio.** 5.1 passthrough or downmix where the official app offers it.
12. **Keep-screen-on.** The screen saver doesn't start during a long video, and does start
    when paused (after the system timeout).
13. **Background.** Pressing Home pauses the video. Coming back shows the paused video and
    Leanback still responds.

## Robustness

14. **Renderer killed** (low-memory TVs): the app reloads instead of crashing. You can
    force it with `adb shell am send-trim-memory`, or by killing the sandboxed renderer
    process.
15. **Offline start:** the error screen appears; OK retries; Back exits.
16. **Old WebView** (before 87, no `DOCUMENT_START_SCRIPT`): the fallback injection runs
    from `onPageStarted`. Expect some modules to miss the first request.
17. **Deeplinks:** `adb shell am start -n io.github.ellisjm69.vacuumtube/.MainActivity -d "https://youtu.be/<id>"`,
    both cold and while running (`onNewIntent`).
18. **Search keyboard:** whether Android's system keyboard pops up over Leanback's
    (VISUAL_ACCEPTANCE.md, known difference 17).
19. **Gamepad** (if you have one): A is OK and B is Back. In the settings overlay, each
    press acts once, not twice.
20. **Cast label:** with "link with TV code", the TV shows up as
    "<device name> (VacuumTube)".
