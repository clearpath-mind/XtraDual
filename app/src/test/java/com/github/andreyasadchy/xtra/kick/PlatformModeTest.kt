package com.github.andreyasadchy.xtra.kick

import org.junit.Assert.assertEquals
import org.junit.Test

class PlatformModeTest {
    @Test
    fun `defaults to twitch and parses kick case-insensitively`() {
        assertEquals(PlatformMode.TWITCH, PlatformMode.fromPref(null))
        assertEquals(PlatformMode.TWITCH, PlatformMode.fromPref(""))
        assertEquals(PlatformMode.TWITCH, PlatformMode.fromPref("twitch"))
        assertEquals(PlatformMode.TWITCH, PlatformMode.fromPref("bogus"))
        assertEquals(PlatformMode.KICK, PlatformMode.fromPref("kick"))
        assertEquals(PlatformMode.KICK, PlatformMode.fromPref("KICK"))
    }
}
