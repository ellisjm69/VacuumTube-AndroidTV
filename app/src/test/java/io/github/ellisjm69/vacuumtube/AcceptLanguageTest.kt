package io.github.ellisjm69.vacuumtube

import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Locale

class AcceptLanguageTest {
    @Test
    fun `formats like chromium`() {
        assertEquals("en-US,en;q=0.9", DocumentInterceptor.acceptLanguage(listOf(Locale.US)))
        assertEquals("de-DE,de;q=0.9,en-US;q=0.8,en;q=0.7", DocumentInterceptor.acceptLanguage(listOf(Locale.GERMANY, Locale.US)))
        assertEquals("en", DocumentInterceptor.acceptLanguage(emptyList()))
    }
}
