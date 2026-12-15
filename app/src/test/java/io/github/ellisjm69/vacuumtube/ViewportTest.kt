package io.github.ellisjm69.vacuumtube

import org.junit.Assert.assertEquals
import org.junit.Test

class ViewportTest {
    @Test
    fun `1080p tv at density 2 zooms out to half`() {
        val v = Viewport(1920, 1080, 2f, 1920, 1080)
        assertEquals(1920, v.cssWidth)
        assertEquals(1080, v.cssHeight)
        assertEquals(0.5, v.pageScale, 1e-9)
        assertEquals(50, v.initialScalePercent)
        assertEquals(1.0, v.effectivePixelRatio, 1e-9)
    }

    @Test
    fun `4k surface at density 4 also lays out 1920 wide, at 2 surface px per css px`() {
        val v = Viewport(3840, 2160, 4f, 3840, 2160)
        assertEquals(1080, v.cssHeight)
        assertEquals(50, v.initialScalePercent)
        assertEquals(2.0, v.effectivePixelRatio, 1e-9)
    }

    @Test
    fun `720p surface at density 1_5 rounds the initial scale down`() {
        val v = Viewport(1280, 720, 1.5f, 1280, 720)
        assertEquals(44, v.initialScalePercent) // 44.44 -> 44, Chromium clamps up to the exact fit
        assertEquals(1080, v.cssHeight)
    }

    @Test
    fun `non 16 by 9 views keep the width and follow the aspect ratio`() {
        assertEquals(1200, Viewport(1920, 1200, 2f, 1920, 1200).cssHeight)
    }
}
