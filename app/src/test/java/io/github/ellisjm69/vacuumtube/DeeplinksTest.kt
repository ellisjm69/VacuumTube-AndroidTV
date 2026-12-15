package io.github.ellisjm69.vacuumtube

import org.junit.Assert.assertEquals
import org.junit.Test

class DeeplinksTest {
    @Test
    fun `youtu_be becomes a watch url, keeping other parameters`() {
        assertEquals("https://www.youtube.com/watch?v=dQw4w9WgXcQ&t=42", Deeplinks.normalize("https://youtu.be/dQw4w9WgXcQ?t=42"))
        assertEquals("https://www.youtube.com/watch?v=dQw4w9WgXcQ", Deeplinks.normalize("youtu.be/dQw4w9WgXcQ"))
        assertEquals("https://www.youtube.com/watch?v=abc&si=x", Deeplinks.normalize("https://www.youtu.be/abc?v=ignored&si=x"))
    }

    @Test
    fun `other links pass through unchanged`() {
        assertEquals("https://www.youtube.com/watch?v=abc", Deeplinks.normalize("https://www.youtube.com/watch?v=abc"))
        assertEquals("https://youtu.be/", Deeplinks.normalize("https://youtu.be/"))
        assertEquals("not a url %%", Deeplinks.normalize("not a url %%"))
    }
}
