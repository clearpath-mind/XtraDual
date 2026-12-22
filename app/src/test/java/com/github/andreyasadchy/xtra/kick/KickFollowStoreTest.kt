package com.github.andreyasadchy.xtra.kick

import com.github.andreyasadchy.xtra.kick.follows.KickFollowStore
import org.junit.Assert.assertEquals
import org.junit.Test

class KickFollowStoreTest {
    @Test
    fun `slug normalisation trims and lowercases`() {
        assertEquals("somechannel", KickFollowStore.normalize("  SomeChannel "))
        assertEquals("somechannel", KickFollowStore.normalize("somechannel"))
    }
}
