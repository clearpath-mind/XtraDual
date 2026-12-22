package com.github.andreyasadchy.xtra.ui.player

import com.github.andreyasadchy.xtra.ui.settings.MaterialPreferenceFragment
import com.github.andreyasadchy.xtra.util.C
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class Release1428FeaturesTest {

    // --- Feature 1: Double-tap side seek preference (off by default) & seek buttons toggle ---

    @Test
    fun doubleTapSeek_blockedWhenPreferenceIsDisabled_soDoubleTapAnywhereTogglesChat() {
        // When player_doubletap_seek is OFF (new 1.4.28 default), left and right sides never trigger seek
        assertFalse(
            PlayerFragment.canDoubleTapSeek(
                isTv = false,
                isMaximized = true,
                isCastActive = false,
                isZoomed = false,
                isLiveStream = false,
                hasLiveTimeline = false,
                isRewoundBehindLive = false,
                zone = -1,
                prefEnabled = false,
            )
        )
        assertFalse(
            PlayerFragment.canDoubleTapSeek(
                isTv = false,
                isMaximized = true,
                isCastActive = false,
                isZoomed = false,
                isLiveStream = false,
                hasLiveTimeline = false,
                isRewoundBehindLive = false,
                zone = 1,
                prefEnabled = false,
            )
        )
        assertFalse(
            PlayerFragment.canDoubleTapSeek(
                isTv = false,
                isMaximized = true,
                isCastActive = false,
                isZoomed = false,
                isLiveStream = true,
                hasLiveTimeline = true,
                isRewoundBehindLive = true,
                zone = -1,
                prefEnabled = false,
            )
        )
        // When explicitly turned ON, side double-tap seek works normally
        assertTrue(
            PlayerFragment.canDoubleTapSeek(
                isTv = false,
                isMaximized = true,
                isCastActive = false,
                isZoomed = false,
                isLiveStream = false,
                hasLiveTimeline = false,
                isRewoundBehindLive = false,
                zone = 1,
                prefEnabled = true,
            )
        )
    }

    @Test
    fun newMobileGesturePrefs_areHiddenOnAndroidTv() {
        assertTrue(C.PLAYER_DOUBLE_TAP_SEEK in MaterialPreferenceFragment.TV_HIDDEN_KEYS)
        assertTrue(C.PLAYER_SEEK_BUTTONS in MaterialPreferenceFragment.TV_HIDDEN_KEYS)
        assertTrue(C.PLAYER_SWIPE_GESTURES in MaterialPreferenceFragment.TV_HIDDEN_KEYS)
    }

    // --- Feature 3: Optional Swipe Brightness (Left) & Volume (Right) Gestures ---

    @Test
    fun swipeGestureZone_splitsLeftBrightnessCenterMinimizeRightVolume() {
        assertEquals(-1, PlayerFragment.resolveSwipeGestureZone(0f, 1000f))
        assertEquals(-1, PlayerFragment.resolveSwipeGestureZone(349f, 1000f))
        assertEquals(0, PlayerFragment.resolveSwipeGestureZone(350f, 1000f))
        assertEquals(0, PlayerFragment.resolveSwipeGestureZone(500f, 1000f))
        assertEquals(0, PlayerFragment.resolveSwipeGestureZone(650f, 1000f))
        assertEquals(1, PlayerFragment.resolveSwipeGestureZone(651f, 1000f))
        assertEquals(1, PlayerFragment.resolveSwipeGestureZone(999f, 1000f))
        assertEquals(0, PlayerFragment.resolveSwipeGestureZone(100f, 0f))
    }

    @Test
    fun verticalSwipeLock_requiresCrossingTouchSlopAndDominatingHorizontalMovement() {
        val slop = 24f
        // Sub-slop movement never locks (taps remain untouched)
        assertFalse(PlayerFragment.shouldLockVerticalSwipeGesture(dx = 0f, dy = 20f, touchSlopPx = slop))
        // Horizontal back-swipe or diagonal drag never hijacks vertical swipe
        assertFalse(PlayerFragment.shouldLockVerticalSwipeGesture(dx = 50f, dy = 30f, touchSlopPx = slop))
        assertFalse(PlayerFragment.shouldLockVerticalSwipeGesture(dx = 30f, dy = 30f, touchSlopPx = slop))
        // Clear vertical swipe up or down locks immediately
        assertTrue(PlayerFragment.shouldLockVerticalSwipeGesture(dx = 5f, dy = -32f, touchSlopPx = slop))
        assertTrue(PlayerFragment.shouldLockVerticalSwipeGesture(dx = 10f, dy = 32f, touchSlopPx = slop))
    }

    @Test
    fun swipeEffectiveSpan_scalesWithLandscapeAndFloorsForPortrait() {
        // Landscape player (1080px tall, density 3): 65% = 702px (> 480px floor)
        assertEquals(702f, PlayerFragment.computeSwipeEffectiveSpanPx(1080f, 3f), 0.1f)
        // Portrait player (600px tall, density 3): 65% = 390px -> floored at 160dp * 3 = 480px
        assertEquals(480f, PlayerFragment.computeSwipeEffectiveSpanPx(600f, 3f), 0.1f)
    }

    @Test
    fun swipeBrightness_increasesUpDecreasesDownAndClampsSafeBounds() {
        // Dragging UP (negative deltaY) raises brightness from 50% to 75%
        assertEquals(0.75f, PlayerFragment.computeSwipeBrightness(0.50f, deltaY = -100f, effectiveSpanPx = 400f), 0.001f)
        // Dragging DOWN (positive deltaY) lowers brightness from 50% to 25%
        assertEquals(0.25f, PlayerFragment.computeSwipeBrightness(0.50f, deltaY = 100f, effectiveSpanPx = 400f), 0.001f)
        // Clamps safely between 0.01f (never unrecoverable black) and 1.0f
        assertEquals(1.0f, PlayerFragment.computeSwipeBrightness(0.80f, deltaY = -500f, effectiveSpanPx = 400f), 0.001f)
        assertEquals(0.01f, PlayerFragment.computeSwipeBrightness(0.20f, deltaY = 500f, effectiveSpanPx = 400f), 0.001f)
    }

    @Test
    fun swipeVolumeStep_scalesAcrossDeviceMaxStepsAndClamps0ToMax() {
        // 15-step Android media stream: start at 50% (step ~7.5), drag up 20% -> 70% -> step 11
        assertEquals(11, PlayerFragment.computeSwipeVolumeStep(0.50f, deltaY = -80f, effectiveSpanPx = 400f, maxVolume = 15))
        // Drag down to bottom -> muted (0)
        assertEquals(0, PlayerFragment.computeSwipeVolumeStep(0.30f, deltaY = 400f, effectiveSpanPx = 400f, maxVolume = 15))
        // Drag up to top -> max (15)
        assertEquals(15, PlayerFragment.computeSwipeVolumeStep(0.80f, deltaY = -400f, effectiveSpanPx = 400f, maxVolume = 15))
    }
}
