package io.github.ellisjm69.vacuumtube

import kotlin.math.floor
import kotlin.math.roundToInt

/**
 * Viewport and scaling. See README, "Viewport and scaling", for why this approach.
 *
 * Leanback is laid out for a 1920x1080 CSS viewport. Android's WebView by default makes
 * 1 CSS px = 1 dp, so a 1080p TV at density 2 (960x540 dp) gives Leanback a 960x540
 * viewport. The page is instead laid out 1920 CSS px wide (a viewport meta from the
 * prelude, with useWideViewPort) and zoomed to fit (loadWithOverviewMode, plus an explicit
 * initial scale). Chromium rasterizes at the final page scale, so this is sharp.
 */
data class Viewport(
    /** The WebView's size in surface pixels. */
    val viewWidthPx: Int,
    val viewHeightPx: Int,
    /** Android density: surface px per dp (= per CSS px at page scale 1). */
    val density: Float,
    /** The current display mode in physical pixels (may exceed the surface on 4K TVs). */
    val physicalWidth: Int,
    val physicalHeight: Int,
) {
    val cssWidth: Int get() = CSS_WIDTH

    /** 1080 on a 16:9 view; follows the view's aspect ratio otherwise. */
    val cssHeight: Int
        get() = if (viewWidthPx > 0) (CSS_WIDTH.toLong() * viewHeightPx / viewWidthPx.toDouble()).roundToInt() else 1080

    /** Page scale that makes the 1920 CSS px layout fill the view's width, relative to 1 CSS px per dp. */
    val pageScale: Double
        get() = if (density > 0) viewWidthPx / density.toDouble() / CSS_WIDTH else 1.0

    /**
     * For WebView.setInitialScale (percent). Rounded down so it never starts above the fit
     * scale: Chromium clamps it up to the page's minimum scale, which is the exact fit.
     */
    val initialScalePercent: Int
        get() = floor(pageScale * 100).toInt().coerceAtLeast(1)

    /** CSS px -> surface px once zoomed to fit (what the prelude reports as devicePixelRatio). */
    val effectivePixelRatio: Double
        get() = if (viewWidthPx > 0) viewWidthPx.toDouble() / CSS_WIDTH else 1.0

    companion object {
        const val CSS_WIDTH = 1920
    }
}
