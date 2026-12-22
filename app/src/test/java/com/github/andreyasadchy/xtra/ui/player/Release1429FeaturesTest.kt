package com.github.andreyasadchy.xtra.ui.player

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class Release1429FeaturesTest {

    @Test
    fun pipDismiss_closesPlayerOnMobile_whenUserDismissesPipWithScreenOnAndNoPipBackgroundAudio() {
        assertTrue(
            PlayerFragment.shouldClosePlayerOnPipDismiss(
                isTv = false,
                isInPipMode = true,
                isInteractive = true,
                isChangingConfigurations = false,
                isCasting = false,
                keepAudioOnPipClosed = false,
            )
        )
    }

    @Test
    fun pipDismiss_keepsPlayerAlive_whenScreenIsLockedOrBackgroundAudioOnPipClosedOrCastingOrConfigChangeOrTv() {
        // Screen locked while in PiP -> keep alive (handled by player_background_audio_pip_locked)
        assertFalse(
            PlayerFragment.shouldClosePlayerOnPipDismiss(
                isTv = false,
                isInPipMode = true,
                isInteractive = false,
                isChangingConfigurations = false,
                isCasting = false,
                keepAudioOnPipClosed = false,
            )
        )
        // User opted into background audio when closing PiP -> keep audio running
        assertFalse(
            PlayerFragment.shouldClosePlayerOnPipDismiss(
                isTv = false,
                isInPipMode = true,
                isInteractive = true,
                isChangingConfigurations = false,
                isCasting = false,
                keepAudioOnPipClosed = true,
            )
        )
        // Configuration change -> never close
        assertFalse(
            PlayerFragment.shouldClosePlayerOnPipDismiss(
                isTv = false,
                isInPipMode = true,
                isInteractive = true,
                isChangingConfigurations = true,
                isCasting = false,
                keepAudioOnPipClosed = false,
            )
        )
        // Active Cast session -> never close
        assertFalse(
            PlayerFragment.shouldClosePlayerOnPipDismiss(
                isTv = false,
                isInPipMode = true,
                isInteractive = true,
                isChangingConfigurations = false,
                isCasting = true,
                keepAudioOnPipClosed = false,
            )
        )
        // Not in PiP (normal app backgrounding) -> never close here
        assertFalse(
            PlayerFragment.shouldClosePlayerOnPipDismiss(
                isTv = false,
                isInPipMode = false,
                isInteractive = true,
                isChangingConfigurations = false,
                isCasting = false,
                keepAudioOnPipClosed = false,
            )
        )
        // Android TV -> never affected
        assertFalse(
            PlayerFragment.shouldClosePlayerOnPipDismiss(
                isTv = true,
                isInPipMode = true,
                isInteractive = true,
                isChangingConfigurations = false,
                isCasting = false,
                keepAudioOnPipClosed = false,
            )
        )
    }
}
