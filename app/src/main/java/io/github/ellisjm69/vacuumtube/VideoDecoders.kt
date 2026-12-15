package io.github.ellisjm69.vacuumtube

import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.os.Build
import android.util.Log

/**
 * Which of YouTube's video codecs this device decodes in hardware.
 *
 * Chromium (WebView) reports a codec as playable whenever *any* decoder exists, including
 * Android's software ones. On a Chromecast with Google TV, for example, AV1 only has
 * c2.android.av1.decoder, so YouTube picks AV1 and 1080p playback drops frames on the CPU,
 * while the official YouTube app uses the hardware VP9 decoder. The page is told which
 * codecs are hardware-backed (vt:device-info -> hardwareDecoders) and stops advertising
 * the others (js/src/android/codecs.js).
 */
object VideoDecoders {
    /** codec family (as it appears in a MIME codecs= string) -> Android MIME type */
    val FAMILIES = linkedMapOf(
        "av01" to "video/av01",
        "vp09" to "video/x-vnd.on2.vp9",
        "hev1" to "video/hevc",
        "avc1" to "video/avc",
    )

    private val SOFTWARE_PREFIXES = listOf("omx.google.", "c2.android.", "omx.ffmpeg.", "c2.ffmpeg.")

    /** Name-based fallback for API < 29, where MediaCodecInfo has no isHardwareAccelerated. */
    fun isSoftwareName(name: String): Boolean {
        val lower = name.lowercase()
        return SOFTWARE_PREFIXES.any { lower.startsWith(it) } || lower.contains(".sw.")
    }

    /** Families with a hardware decoder, from (name, mime types, hardware?) triples. */
    fun hardwareFamilies(decoders: List<Triple<String, List<String>, Boolean>>): List<String> =
        FAMILIES.filter { (_, mime) ->
            decoders.any { (_, types, hardware) -> hardware && types.any { it.equals(mime, ignoreCase = true) } }
        }.keys.toList()

    /** null when the codec list can't be read: then nothing is filtered. */
    fun hardwareFamilies(): List<String>? = try {
        val decoders = MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos
            .filter { !it.isEncoder }
            .map { Triple(it.name, it.supportedTypes.toList(), isHardware(it)) }
        hardwareFamilies(decoders)
    } catch (e: Exception) {
        Log.w("VT", "couldn't read the decoder list", e)
        null
    }

    private fun isHardware(info: MediaCodecInfo): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            info.isHardwareAccelerated && !info.isSoftwareOnly
        } else {
            !isSoftwareName(info.name)
        }
}
