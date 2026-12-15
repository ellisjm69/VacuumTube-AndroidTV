# Visual acceptance checklist

Run this on a real TV, comparing VacuumTube against the official YouTube app **on the same
device, same account, same language and same content**. Do the whole list once on a 1080p
display and once on a 4K display. A 4K TV set to 1080p output doesn't count as 4K.

UI fidelity is the top acceptance criterion. Any difference you can see is a finding, even
a small one.

## Before you start

1. Install a **debug** build (`./gradlew assembleDebug`), so the page can be inspected from
   `chrome://inspect`.
2. Launch it and read the viewport report:
   ```sh
   adb logcat -s VT.Console | grep vt-android
   ```
   It should show `viewport 1920x1080 css, expected 1920x1080`, and `page scale` should equal
   surface width / density / 1920 (0.5 on a typical 1080p TV). If the width isn't 1920, stop:
   everything below will be the wrong size.
3. Note whether it says `csp rewritten: true`. If it's false, also run the "CSP fallback"
   checks at the end.
4. Take screenshots of both apps at each step:
   ```sh
   adb exec-out screencap -p > official-home-1080.png
   adb exec-out screencap -p > vt-home-1080.png
   ```
   Video frames are usually on a hardware overlay and come out black in screenshots, which
   is expected. Judge video quality by eye.
5. Record the display's output mode (`adb shell dumpsys display | grep -m1 mActiveModeId`
   and the mode list) and the app surface size from the viewport report.

How to judge each column:

- **Size**: overlay the two screenshots, or measure in an image editor. Tiles, text and
  icons should match to within a pixel or two at the same position.
- **Spacing**: gaps between tiles and rows, and the margins from the screen edges.
- **Fonts**: typeface, weight, hinting and anti-aliasing. Zoom both screenshots to 200%.
- **Thumbnails**: zoom to 200%. Look for softness, scaling artifacts or WebP banding.
- **Focus**: highlight colour, border width, the scale-up of the focused tile, and the
  shadow.
- **Animation**: focus movement, row scrolling, guide open/close and page transitions.
  Look for dropped frames, stutter and tearing. With a debug build, the DevTools
  Performance panel shows frame times.

Mark each cell ✅ same, ⚠️ minor difference, or ❌ clearly different, and write down what
differs.

## Screens

### 1. Home

| check | 1080p | 4K | notes |
|---|---|---|---|
| Number of tiles per row, including the partly visible last one | | | |
| Tile size, title size, number of title lines | | | |
| Gaps between tiles and rows, top and left margins | | | |
| Font rendering of titles, channel names, view counts | | | |
| Thumbnail sharpness | | | |
| Focus highlight on a tile (border, scale, shadow) | | | |
| Smoothness moving across a row and scrolling down rows | | | |
| Startup: what shows between launch and home (official: YouTube splash) | | | |
| Shelves present: Shorts shelf (if `hide_shorts` is off), no ads (adblock on by default) | | | expected difference: ads |

### 2. Search

| check | 1080p | 4K | notes |
|---|---|---|---|
| Leanback's on-screen keyboard: key size, layout, font | | | |
| **No Android system keyboard appears over it** when search opens or a key is pressed | | | known risk, see below |
| Suggestions list: size, spacing, focus | | | |
| Results grid: tile size, spacing, sharpness | | | |
| Mic button: present? what happens when pressed? | | | voice search is out of scope |
| Typing feel: repeat speed when holding a d-pad direction on the keyboard | | | |

### 3. Watch page with the player controls open

| check | 1080p | 4K | notes |
|---|---|---|---|
| Control bar: button size, icon sharpness, spacing | | | |
| Progress bar thickness, scrubber, time text | | | |
| Title, channel, and description panel text | | | |
| Focus highlight on control buttons | | | |
| Seek preview thumbnails (storyboard) sharpness | | | |
| Fade-in/fade-out of the controls | | | |
| No grey "play" poster or white flash before the video starts | | | |
| Video: highest quality offered in the quality menu (4K TV: 2160p) | | | |
| Video: actually plays at that quality (stats for nerds) and at 60 fps where the source is | | | |
| Captions: size, position, background | | | |
| Media keys: play/pause, ff/rew, next/previous on the remote | | | |
| Back from the player returns where the official app returns | | | |
| SponsorBlock skip notice (with SponsorBlock on) | | | VacuumTube addition |
| Remaining time display (feature on) | | | VacuumTube addition |
| Dislike count (Return YouTube Dislike on) | | | VacuumTube addition |

### 4. Channel page

| check | 1080p | 4K | notes |
|---|---|---|---|
| Banner and avatar size and sharpness | | | |
| Channel name and subscriber line fonts | | | |
| Tabs row: size, spacing, focus | | | |
| Video grid: tile size, spacing | | | |
| Scrolling smoothness | | | |

### 5. Guide sidebar

| check | 1080p | 4K | notes |
|---|---|---|---|
| Collapsed rail: icon size and spacing | | | |
| Expanded guide: width, item text, icons, account avatar | | | |
| Open/close animation | | | |
| Focus highlight on items | | | |
| Tabs present and in the same order (guide-tabs setting can hide some) | | | |

### 6. VacuumTube settings overlay

Open it from YouTube's settings: the "VacuumTube" category at the top, then its button.

| check | 1080p | 4K | notes |
|---|---|---|---|
| The VacuumTube category in YouTube's settings looks like the native categories | | | VacuumTube addition |
| The overlay is styled: cards, toggles, tabs, not plain unstyled text | | | if unstyled, CSP fallback failed |
| Size and text legible from the couch; matches desktop VacuumTube's look | | | |
| D-pad moves between tabs and rows; OK toggles; Back goes back, then closes | | | |
| Tabs: General, Playback, Appearance, Advanced; no "Controls" | | | |
| No desktop-only rows: fullscreen, window decorations, keep on top, pause on blur, hardware decoding, Wayland HDR, controller support, touch overlay, device discoverability, userstyles, auto update, ultrawide | | | |
| About page: icon, "Android TV" platform, update status "not supported" | | | |
| Toggling a setting takes effect (e.g. hide Shorts, then go home) | | | |

### CSP fallback (only if `csp rewritten: false`)

| check | result | notes |
|---|---|---|
| Settings overlay is styled (injected styles got the page's nonce) | | |
| SponsorBlock segments load (logcat: no `routed fetch failed`) | | |
| Dislikes appear | | |
| DeArrow titles change; DeArrow thumbnails will **not** load (no fallback) | | |
| No "unable to load / bot check" errors from YouTube | | |

## Differences already known

These are expected or likely. Confirm each one and note anything else you find.

**Intended (VacuumTube features or scope):**

1. No ads by default (adblock). The "Continue watching?" prompt, Shorts and super-resolution
   formats only change if you turn those settings on.
2. YouTube's settings gain a "VacuumTube" category at the top and lose the "open source
   licenses" (Credits) entry, as on desktop.
3. The settings overlay has VacuumTube's own design, not YouTube's.
4. VacuumTube additions where enabled: SponsorBlock notices, dislikes, DeArrow titles and
   thumbnails, remaining time, music mode, screensaver dimming.
5. Voice search doesn't work. Leanback may still show a mic button.
6. Phones can't find the TV with "cast" (DIAL). Linking with a TV code is untested.
7. In other devices' cast lists the TV is named "<Android device name> (VacuumTube)".

**Platform differences that could show:**

8. Startup shows a black screen until Leanback's own loading screen appears. There's no
   native splash.
9. Fonts come from YouTube's web fonts rendered by Chromium (WebView). Cobalt bundles its own
   font files and rasterizer, so weight and hinting may differ slightly.
10. CSS `resolution` media queries report Android's density (e.g. 2dppx), not 1. Anything in
    Leanback that keys off them could pick different assets.
11. Pressing Back on the home screen ends in the app finishing, after whatever exit prompt
    Leanback shows. The official app may instead go to the background and keep its state.
12. Leaving the app pauses playback. Coming back shows the paused video, not a resumed one.
13. Volume set from a phone (cast remote control) moves VacuumTube's on-screen indicator and
    the player volume, not the TV's system volume.
14. Animation smoothness depends on WebView's compositor. Low-end chipsets may drop frames
    where Cobalt doesn't.
15. HDR playback depends on WebView reporting `(dynamic-range: high)` and on the chipset.
    It may be missing where the official app has it.
16. Codec and DRM support (VP9, AV1, Widevine L1/L3) is WebView's, not Cobalt's. Maximum
    quality and protected content can differ by device.
17. **Risk:** when Leanback focuses its search field, Android's system keyboard may pop up
    over Leanback's keyboard. If it does, it's a clear difference. The fix would be a
    WebView subclass that refuses an input connection, at the cost of typing on a hardware
    keyboard. It isn't done blind.
18. If the CSP rewrite fails on a device: DeArrow thumbnails are missing.
19. Gamepads: A and B work as OK and Back. Other buttons do nothing, while upstream maps
    start, select and L3 to volume and mute.
