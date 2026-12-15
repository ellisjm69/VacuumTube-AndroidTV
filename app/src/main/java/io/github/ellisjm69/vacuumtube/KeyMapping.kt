package io.github.ellisjm69.vacuumtube

import android.view.KeyEvent

/**
 * Remote keys WebView doesn't turn into DOM events Leanback understands.
 *
 * D-pad, Enter/D-pad center and digits are left to WebView, which delivers them as trusted
 * DOM key events (arrows 37-40, Enter 13). Back is turned into Escape by MainActivity.
 *
 * Media and colour keys are consumed here and handed to the page with the key codes Cobalt
 * uses for them (starboard/key.h; Cobalt's Android input mapping sends the same codes), via
 * the prelude's `vt:key` listener, so they work the same on every WebView version.
 */
object KeyMapping {
    // starboard SbKey values
    const val SB_KEY_PAUSE = 0x13
    const val SB_KEY_MEDIA_NEXT_TRACK = 0xB0
    const val SB_KEY_MEDIA_PREV_TRACK = 0xB1
    const val SB_KEY_MEDIA_STOP = 0xB2
    const val SB_KEY_MEDIA_PLAY_PAUSE = 0xB3
    const val SB_KEY_MEDIA_REWIND = 0xE3
    const val SB_KEY_MEDIA_FAST_FORWARD = 0xE4
    const val SB_KEY_PLAY = 0xFA
    const val SB_KEY_RED = 0x193
    const val SB_KEY_GREEN = 0x194
    const val SB_KEY_YELLOW = 0x195
    const val SB_KEY_BLUE = 0x196
    const val SB_KEY_CHANNEL_UP = 0x1AB
    const val SB_KEY_CHANNEL_DOWN = 0x1AC
    const val SB_KEY_INFO = 0x1C9
    const val SB_KEY_GUIDE = 0x1CA
    const val SB_KEY_SUBTITLE = 0x1CC

    private val cobaltCodes = mapOf(
        KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE to SB_KEY_MEDIA_PLAY_PAUSE,
        KeyEvent.KEYCODE_HEADSETHOOK to SB_KEY_MEDIA_PLAY_PAUSE,
        KeyEvent.KEYCODE_MEDIA_PLAY to SB_KEY_PLAY,
        KeyEvent.KEYCODE_MEDIA_PAUSE to SB_KEY_PAUSE,
        KeyEvent.KEYCODE_MEDIA_STOP to SB_KEY_MEDIA_STOP,
        KeyEvent.KEYCODE_MEDIA_NEXT to SB_KEY_MEDIA_NEXT_TRACK,
        KeyEvent.KEYCODE_MEDIA_PREVIOUS to SB_KEY_MEDIA_PREV_TRACK,
        KeyEvent.KEYCODE_MEDIA_FAST_FORWARD to SB_KEY_MEDIA_FAST_FORWARD,
        KeyEvent.KEYCODE_MEDIA_REWIND to SB_KEY_MEDIA_REWIND,
        KeyEvent.KEYCODE_PROG_RED to SB_KEY_RED,
        KeyEvent.KEYCODE_PROG_GREEN to SB_KEY_GREEN,
        KeyEvent.KEYCODE_PROG_YELLOW to SB_KEY_YELLOW,
        KeyEvent.KEYCODE_PROG_BLUE to SB_KEY_BLUE,
        KeyEvent.KEYCODE_CHANNEL_UP to SB_KEY_CHANNEL_UP,
        KeyEvent.KEYCODE_CHANNEL_DOWN to SB_KEY_CHANNEL_DOWN,
        KeyEvent.KEYCODE_INFO to SB_KEY_INFO,
        KeyEvent.KEYCODE_GUIDE to SB_KEY_GUIDE,
        KeyEvent.KEYCODE_CAPTIONS to SB_KEY_SUBTITLE,
    )

    /** The Cobalt key code to send to the page for an Android key, or null to let WebView handle it. */
    fun cobaltKeyCode(androidKeyCode: Int): Int? = cobaltCodes[androidKeyCode]

    /** Keys that act as Back. Gamepad B is Back on Android TV. */
    fun isBack(androidKeyCode: Int): Boolean =
        androidKeyCode == KeyEvent.KEYCODE_BACK || androidKeyCode == KeyEvent.KEYCODE_BUTTON_B

    /**
     * Gamepad face buttons arrive as BUTTON_* key events, which WebView doesn't map to
     * anything Leanback uses. A selects, like a remote's centre button.
     */
    fun gamepadReplacement(androidKeyCode: Int): Int? = when (androidKeyCode) {
        KeyEvent.KEYCODE_BUTTON_A -> KeyEvent.KEYCODE_DPAD_CENTER
        else -> null
    }
}
