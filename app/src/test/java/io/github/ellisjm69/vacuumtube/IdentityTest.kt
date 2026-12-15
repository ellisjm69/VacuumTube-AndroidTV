package io.github.ellisjm69.vacuumtube

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class IdentityTest {
    private val json = JSONObject(
        """
        {"brand":"VacuumTube","cobaltVersion":"27.lts.3.1040976-gold","cobaltMajorVersion":"27",
         "v8Version":"13.8.258.54","starboardVersion":"18","clientHintPlatform":"Starboard",
         "appId":"rocks.shy.VacuumTube","version":"2.1.3",
         "googleHosts":["youtube.com","googlevideo.com","google.com"]}
        """,
    )

    @Test
    fun `user agent matches what upstream sends from linux arm64`() {
        val identity = Identity.fromJson(json, abi = "arm64-v8a", modelYear = 2026)
        assertEquals(
            "Mozilla/5.0 (X11; Linux aarch64) Cobalt/27.lts.3.1040976-gold (unlike Gecko) v8/13.8.258.54-jit gles " +
                "Starboard/18, VacuumTube_DESKTOP_arm64_2026/2.1.3 (VacuumTube, Linux) rocks.shy.VacuumTube/2.1.3",
            identity.userAgent,
        )
    }

    @Test
    fun `client hints match ua_js`() {
        val identity = Identity.fromJson(json, abi = "armeabi-v7a", modelYear = 2026)
        assertEquals("27.lts.3", identity.clientHintFullVersion)
        assertEquals("arm", identity.clientHintArchitecture)
        assertEquals(32, identity.clientHintBitness)
        assertEquals("\"VacuumTube\";v=\"27\"", identity.clientHintHeaders["sec-ch-ua"])
        assertEquals("\"Starboard\"", identity.clientHintHeaders["sec-ch-ua-platform"])
        assertEquals("VacuumTube_DESKTOP_arm_2026", Regex("VacuumTube_[A-Z]+_[a-z0-9]+_\\d+").find(identity.userAgent)!!.value)
    }

    @Test
    fun `google hosts match exactly or as subdomains`() {
        val identity = Identity.fromJson(json, abi = "arm64-v8a", modelYear = 2026)
        assertTrue(identity.isGoogleHost("www.youtube.com"))
        assertTrue(identity.isGoogleHost("rr3---sn-abc.googlevideo.com"))
        assertTrue(identity.isGoogleHost("YOUTUBE.COM"))
        assertFalse(identity.isGoogleHost("notyoutube.com"))
        assertFalse(identity.isGoogleHost("youtube.com.evil.example"))
        assertFalse(identity.isGoogleHost(null))
    }
}
