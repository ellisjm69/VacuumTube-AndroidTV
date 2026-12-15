package io.github.ellisjm69.vacuumtube

import org.json.JSONObject
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NavigationPolicyTest {
    private val policy = NavigationPolicy(
        Identity.fromJson(
            JSONObject(
                """{"brand":"b","cobaltVersion":"1.2.3-x","cobaltMajorVersion":"1","v8Version":"1","starboardVersion":"1",
                   "clientHintPlatform":"Starboard","appId":"a","version":"1","googleHosts":["youtube.com","google.com"]}""",
            ),
            abi = "arm64-v8a",
            modelYear = 2026,
        ),
    )

    @Test
    fun `youtube and google are allowed`() {
        assertTrue(policy.allows("https://www.youtube.com/tv#/watch?v=x", isMainFrame = true))
        assertTrue(policy.allows("https://accounts.google.com/o/oauth2", isMainFrame = true))
    }

    @Test
    fun `everything else is refused`() {
        assertFalse(policy.allows("https://example.com/", isMainFrame = true))
        assertFalse(policy.allows("https://youtube.com.example.com/", isMainFrame = true))
        assertFalse(policy.allows("intent://foo#Intent;end", isMainFrame = true))
        assertFalse(policy.allows("market://details?id=x", isMainFrame = true))
        assertFalse(policy.allows("javascript:alert(1)", isMainFrame = true))
        assertFalse(policy.allows("data:text/html,hi", isMainFrame = true))
    }

    @Test
    fun `frames may use about, data and blob documents`() {
        assertTrue(policy.allows("about:blank", isMainFrame = false))
        assertTrue(policy.allows("data:text/html,hi", isMainFrame = false))
        assertTrue(policy.allows("blob:https://www.youtube.com/1234", isMainFrame = false))
        assertFalse(policy.allows("https://example.com/", isMainFrame = false))
    }
}
