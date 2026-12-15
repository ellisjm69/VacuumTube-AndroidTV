package io.github.ellisjm69.vacuumtube

import android.view.KeyEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class KeyMappingTest {
    @Test
    fun `media keys use cobalt key codes`() {
        assertEquals(179, KeyMapping.cobaltKeyCode(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE))
        assertEquals(250, KeyMapping.cobaltKeyCode(KeyEvent.KEYCODE_MEDIA_PLAY))
        assertEquals(19, KeyMapping.cobaltKeyCode(KeyEvent.KEYCODE_MEDIA_PAUSE))
        assertEquals(228, KeyMapping.cobaltKeyCode(KeyEvent.KEYCODE_MEDIA_FAST_FORWARD))
        assertEquals(227, KeyMapping.cobaltKeyCode(KeyEvent.KEYCODE_MEDIA_REWIND))
        assertEquals(176, KeyMapping.cobaltKeyCode(KeyEvent.KEYCODE_MEDIA_NEXT))
        assertEquals(177, KeyMapping.cobaltKeyCode(KeyEvent.KEYCODE_MEDIA_PREVIOUS))
    }

    @Test
    fun `navigation keys are left to WebView`() {
        for (key in listOf(KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_0)) {
            assertNull(KeyMapping.cobaltKeyCode(key))
        }
    }

    @Test
    fun `back and gamepad`() {
        assertTrue(KeyMapping.isBack(KeyEvent.KEYCODE_BACK))
        assertTrue(KeyMapping.isBack(KeyEvent.KEYCODE_BUTTON_B))
        assertEquals(KeyEvent.KEYCODE_DPAD_CENTER, KeyMapping.gamepadReplacement(KeyEvent.KEYCODE_BUTTON_A))
    }
}
