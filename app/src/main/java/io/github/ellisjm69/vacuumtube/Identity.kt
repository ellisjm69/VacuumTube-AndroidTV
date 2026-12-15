package io.github.ellisjm69.vacuumtube

import android.content.Context
import android.os.Build
import org.json.JSONObject
import java.util.Calendar

/**
 * The identity VacuumTube presents to YouTube: a Cobalt-style user agent and matching
 * client hints. Port of upstream src/ua.js; the constants (Cobalt/V8/Starboard versions,
 * brand, appId, Google hosts) are generated from ua.js into assets/identity.json by js/build.mjs,
 * so a re-sync picks up new versions. The string's format is ported by hand below, and the
 * JS build fails if upstream changes it.
 *
 * Leanback only serves a user agent from one of the TV/console apps and picks a lot from
 * it (UI quality, thumbnails, player build). See the comment at the top of upstream ua.js.
 */
data class Identity(
    val brand: String,
    val cobaltVersion: String,
    val cobaltMajorVersion: String,
    val v8Version: String,
    val starboardVersion: String,
    val clientHintPlatform: String,
    val appId: String,
    val version: String,
    val googleHosts: List<String>,
    val abi: String,
    val modelYear: Int,
) {
    /**
     * Upstream on Linux reports `X11; Linux <arch>` with model "Linux" and is known to work,
     * so the port keeps that rather than inventing an Android form YouTube might treat differently.
     */
    val osString: String
        get() = "X11; Linux ${linuxArch(abi)}"

    val model: String
        get() = "Linux"

    val userAgent: String
        get() = "Mozilla/5.0 ($osString) Cobalt/$cobaltVersion (unlike Gecko) v8/$v8Version-jit gles " +
            "Starboard/$starboardVersion, ${brand}_${DEVICE_TYPE}_${chipset(abi)}_$modelYear/$version " +
            "($brand, $model) $appId/$version"

    /** For anything that isn't YouTube/Google (SponsorBlock, DeArrow, Return YouTube Dislike). */
    val genericUserAgent: String
        get() = "VacuumTube/$version"

    /** "27.lts.3" from "27.lts.3.1040976-gold", as ua.js computes it. */
    val clientHintFullVersion: String
        get() = cobaltVersion.substringBefore('-').split('.').take(3).joinToString(".")

    val clientHintArchitecture: String
        get() = if (abi.startsWith("arm")) "arm" else "x86"

    val clientHintBitness: Int
        get() = if (abi == "armeabi-v7a" || abi == "armeabi" || abi == "x86") 32 else 64

    /** sec-ch-ua headers for requests native makes itself (DocumentInterceptor). */
    val clientHintHeaders: Map<String, String>
        get() = mapOf(
            "sec-ch-ua" to "\"$brand\";v=\"$cobaltMajorVersion\"",
            "sec-ch-ua-mobile" to "?0",
            "sec-ch-ua-platform" to "\"$clientHintPlatform\"",
            "sec-ch-ua-full-version-list" to "\"$brand\";v=\"$clientHintFullVersion\"",
            "sec-ch-ua-full-version" to "\"$clientHintFullVersion\"",
            "sec-ch-ua-platform-version" to "\"\"",
            "sec-ch-ua-arch" to "\"$clientHintArchitecture\"",
            "sec-ch-ua-bitness" to "\"$clientHintBitness\"",
            "sec-ch-ua-model" to "\"\"",
            "sec-ch-ua-wow64" to "?0",
        )

    fun isGoogleHost(host: String?): Boolean {
        if (host.isNullOrEmpty()) return false
        val h = host.lowercase()
        return googleHosts.any { h == it || h.endsWith(".$it") }
    }

    companion object {
        /**
         * The device type in the user agent. Upstream uses DESKTOP (what Cobalt's desktop Linux
         * build reports), which is known to work. "ATV" is what Android TV builds of Cobalt
         * report; change it here to try that.
         */
        const val DEVICE_TYPE = "DESKTOP"

        fun load(context: Context): Identity {
            val json = context.assets.open("identity.json").bufferedReader().use { JSONObject(it.readText()) }
            return fromJson(json, Build.SUPPORTED_ABIS.firstOrNull() ?: "arm64-v8a", Calendar.getInstance().get(Calendar.YEAR))
        }

        fun fromJson(json: JSONObject, abi: String, modelYear: Int): Identity {
            val hosts = json.getJSONArray("googleHosts")
            return Identity(
                brand = json.getString("brand"),
                cobaltVersion = json.getString("cobaltVersion"),
                cobaltMajorVersion = json.getString("cobaltMajorVersion"),
                v8Version = json.getString("v8Version"),
                starboardVersion = json.getString("starboardVersion"),
                clientHintPlatform = json.getString("clientHintPlatform"),
                appId = json.getString("appId"),
                version = json.getString("version"),
                googleHosts = List(hosts.length()) { hosts.getString(it) },
                abi = abi,
                modelYear = modelYear,
            )
        }

        /** What `uname -m` would say; upstream uses aarch64 / x86_64. */
        fun linuxArch(abi: String): String = when (abi) {
            "arm64-v8a" -> "aarch64"
            "armeabi-v7a", "armeabi" -> "armv7l"
            "x86_64" -> "x86_64"
            "x86" -> "i686"
            else -> abi
        }

        /** Cobalt strips everything but alphanumerics; mirrors getChipset() in ua.js. */
        fun chipset(abi: String): String = when (abi) {
            "arm64-v8a" -> "arm64"
            "armeabi-v7a", "armeabi" -> "arm"
            "x86_64" -> "x8664"
            "x86" -> "x86"
            else -> abi.replace(Regex("[^a-zA-Z0-9]"), "").ifEmpty { "Unknown" }
        }

        /** Node's process.arch names, which the about page's locale uses. */
        fun nodeArch(abi: String): String = when (abi) {
            "arm64-v8a" -> "arm64"
            "armeabi-v7a", "armeabi" -> "arm"
            "x86_64" -> "x64"
            "x86" -> "ia32"
            else -> abi
        }
    }
}
