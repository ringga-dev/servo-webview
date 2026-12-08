package ngga.ring.servo_webview

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import ngga.ring.servo_webview.samples.SampleDestination
import ngga.ring.servo_webview.samples.normalizeSampleUrl

class SampleCatalogTest {

    @Test
    fun catalogHasOnePagePerFeatureArea() {
        // Satu halaman per area fitur library, tanpa judul ganda.
        assertEquals(16, SampleDestination.entries.size)
        assertEquals(
            SampleDestination.entries.size,
            SampleDestination.entries.map { it.title }.distinct().size,
        )
        SampleDestination.entries.forEach { destination ->
            assertTrue(destination.description.isNotBlank(), destination.name)
            assertTrue(destination.apis.isNotEmpty(), destination.name)
        }
    }

    @Test
    fun normalizeSampleUrlAddsSchemeWhenMissing() {
        assertEquals("https://servo.org", normalizeSampleUrl("servo.org"))
        assertEquals("https://servo.org", normalizeSampleUrl("  servo.org "))
        assertEquals("https://servo.org", normalizeSampleUrl("https://servo.org"))
        assertEquals("http://example.com", normalizeSampleUrl("http://example.com"))
        assertEquals("https://servo.org", normalizeSampleUrl(""))
    }
}
