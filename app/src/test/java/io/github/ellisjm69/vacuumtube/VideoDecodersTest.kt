package io.github.ellisjm69.vacuumtube

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VideoDecodersTest {
    @Test
    fun chromecastWithGoogleTv() {
        //decoders seen on a Chromecast with Google TV (sabrina, Android 14)
        val decoders = listOf(
            Triple("c2.android.av1.decoder", listOf("video/av01"), false),
            Triple("c2.amlogic.vp9.decoder", listOf("video/x-vnd.on2.vp9"), true),
            Triple("c2.android.vp9.decoder", listOf("video/x-vnd.on2.vp9"), false),
            Triple("c2.amlogic.avc.decoder", listOf("video/avc"), true),
            Triple("c2.amlogic.hevc.decoder", listOf("video/hevc"), true),
        )
        assertEquals(listOf("vp09", "hev1", "avc1"), VideoDecoders.hardwareFamilies(decoders))
    }

    @Test
    fun softwareNames() {
        assertTrue(VideoDecoders.isSoftwareName("c2.android.av1.decoder"))
        assertTrue(VideoDecoders.isSoftwareName("OMX.google.vp9.decoder"))
        assertTrue(VideoDecoders.isSoftwareName("c2.vendor.sw.av1.decoder"))
        assertFalse(VideoDecoders.isSoftwareName("c2.amlogic.vp9.decoder"))
        assertFalse(VideoDecoders.isSoftwareName("OMX.MTK.VIDEO.DECODER.AV1"))
    }
}
