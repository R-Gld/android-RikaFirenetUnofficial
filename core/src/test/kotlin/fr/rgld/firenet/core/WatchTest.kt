package fr.rgld.firenet.core

import fr.rgld.firenet.core.alert.Watch
import fr.rgld.firenet.core.alert.checkInterval
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class WatchTest {
    private val hour = 3_600_000L
    private val day = 24 * hour

    @Test fun `checks get rarer without the app, but stay hourly while the stove heats`() {
        fun off(days: Int) = checkInterval(15, days * day, heats = false, failed = false)
        assertEquals(listOf(15, 180, 1440, 1440), listOf(off(1), off(10), off(60), off(400)))
        assertEquals(60, checkInterval(15, 60 * day, heats = true, failed = false))
        assertEquals(60, checkInterval(15, 60 * day, heats = false, failed = true))
        assertEquals(15, checkInterval(15, -day, heats = false, failed = false)) // the clock went back
    }

    @Test fun `a refused login is tried again an hour later, then daily, forever`() {
        val once = Watch().failed(0, refused = true)
        assertFalse(once.mayTry(hour / 2))
        assertTrue(once.mayTry(hour))
        assertNull(once.warning(0))
        val twice = once.failed(hour, refused = true)
        assertEquals(Watch.Warning.LOGIN, twice.warning(hour))
        assertFalse(twice.mayTry(hour + hour))
        assertTrue(twice.mayTry(hour + day))
        assertTrue(twice.failed(2 * day, refused = true).mayTry(3 * day))
    }

    @Test fun `a day without any successful check is reported, then weekly`() {
        var watch = Watch().succeeded(0)
        for (h in 1L..24) {
            watch = watch.failed(h * hour, refused = false)
            assertNull(watch.warning(h * hour))
        }
        watch = watch.failed(25 * hour, refused = false)
        assertEquals(Watch.Warning.BLIND, watch.warning(25 * hour))
        watch = watch.copy(warnedAt = 25 * hour)
        assertNull(watch.warning(3 * day))
        assertEquals(Watch.Warning.BLIND, watch.warning(9 * day))
        assertNull(watch.succeeded(9 * day).warning(9 * day))
    }

    @Test fun `the watch survives storage and corruption`() {
        val watch = Watch().succeeded(5).failed(9, refused = true)
        assertEquals(watch, Watch.fromJson(watch.toJson()))
        assertEquals(Watch(), Watch.fromJson("{oops"))
        assertEquals(Watch(), Watch.fromJson(null))
    }
}
