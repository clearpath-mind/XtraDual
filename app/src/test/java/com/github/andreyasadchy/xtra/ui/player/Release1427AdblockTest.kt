package com.github.andreyasadchy.xtra.ui.player

import com.github.andreyasadchy.xtra.model.ui.VideoSwap
import com.github.andreyasadchy.xtra.ui.tv.TvAdblockBackupPolicy
import com.github.andreyasadchy.xtra.util.C
import com.github.andreyasadchy.xtra.util.TwitchApiHelper
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class Release1427AdblockTest {

    @Before
    fun setUp() {
        TvAdblockBackupPolicy.clearWinnersForTest()
    }

    @After
    fun tearDown() {
        TvAdblockBackupPolicy.clearWinnersForTest()
    }

    @Test
    fun midrollSignedIn_skipsPs4_putsConnectedNonWebFirst_dropsConnectedWeb_andReachesProxiesAfter10() {
        val proxies = TvAdblockBackupPolicy.buildLastResortProxyCandidates(
            channelLogin = "shroud",
            supportedCodecs = "av1,h265,h264",
            configuredProxies = emptyList(),
            isHostFailed = { false },
            timeZoneId = "America/New_York",
        )
        val candidates = TvAdblockBackupPolicy.buildClassicSwapCandidates(
            savedSwaps = emptyList(),
            adblockEnabled = true,
            lastResortProxies = proxies,
            includeSignedInFallback = true,
            isMidroll = true,
        )

        val firstProxyIdx = candidates.indexOfFirst { it.isProxy }
        assertEquals(10, firstProxyIdx)

        val direct = candidates.subList(0, firstProxyIdx)
        assertTrue("PS4 must be skipped on midrolls", direct.none { it.platform == "ps4" })
        assertTrue(
            "Connected Web profiles must never be probed (0% midroll success)",
            direct.none { it.platform == "web" && it.useAuthToken },
        )
        assertEquals(
            listOf(
                "android/site:auth",
                "ios/site:auth",
                "android/mobile_feed:auth",
                "web/site:anon",
                "ios/site:anon",
                "android/site:anon",
                "android/mobile_feed:anon",
                "web/frontpage:anon",
                "android/autoplay:auth",
                "android/autoplay:anon",
            ),
            direct.map { "${it.platform}/${it.playerType}:${if (it.useAuthToken) "auth" else "anon"}" },
        )
        assertTrue(candidates.subList(firstProxyIdx, candidates.size).all { it.isProxy && !it.isUserConfiguredProxy })
    }

    @Test
    fun prerollVsMidroll_loggedOutShortlist_has7OnPrerollAnd6OnMidroll() {
        val proxies = TvAdblockBackupPolicy.buildLastResortProxyCandidates(
            channelLogin = "zerator",
            supportedCodecs = "av1,h265,h264",
            configuredProxies = emptyList(),
            isHostFailed = { false },
            timeZoneId = "Europe/Paris",
        )

        val preroll = TvAdblockBackupPolicy.buildClassicSwapCandidates(
            savedSwaps = emptyList(),
            adblockEnabled = true,
            lastResortProxies = proxies,
            includeSignedInFallback = false,
            isMidroll = false,
        )
        val prerollProxyIdx = preroll.indexOfFirst { it.isProxy }
        assertEquals(7, prerollProxyIdx)
        assertEquals(
            listOf("ps4/site", "web/site", "ios/site", "android/site", "android/mobile_feed", "web/frontpage", "android/autoplay"),
            preroll.subList(0, prerollProxyIdx).map { "${it.platform}/${it.playerType}" },
        )

        val midroll = TvAdblockBackupPolicy.buildClassicSwapCandidates(
            savedSwaps = emptyList(),
            adblockEnabled = true,
            lastResortProxies = proxies,
            includeSignedInFallback = false,
            isMidroll = true,
        )
        val midrollProxyIdx = midroll.indexOfFirst { it.isProxy }
        assertEquals(6, midrollProxyIdx)
        assertEquals(
            listOf("web/site", "ios/site", "android/site", "android/mobile_feed", "web/frontpage", "android/autoplay"),
            midroll.subList(0, midrollProxyIdx).map { "${it.platform}/${it.playerType}" },
        )
    }

    @Test
    fun upgradingLegacySavedSwaps_filtersRetiredDefaults_butPreservesCustomUserEntries() {
        val legacyDbRows = listOf(
            VideoSwap("android", "autoplay", 0, enabled = true),
            VideoSwap("web", "frontpage", 1, enabled = true),
            VideoSwap("web", "site", 2, enabled = true),
            VideoSwap("ios", "site", 3, enabled = true),
            VideoSwap("ps5", "site", 4, enabled = true),
            VideoSwap("web", "channel_home_live", 5, enabled = true),
            VideoSwap("web", "dashboard", 6, enabled = true),
            VideoSwap("web", "mobile_web", 7, enabled = true),
            VideoSwap("web", "picture-by-picture", 8, enabled = true),
            VideoSwap("web", "embed", 9, enabled = true),
            VideoSwap("web", "thunderdome", 10, enabled = true),
            VideoSwap("web", "popout", 11, enabled = true),
            VideoSwap("web", "my_custom_player", 12, enabled = true),
        )

        val midroll = TvAdblockBackupPolicy.buildClassicSwapCandidates(
            savedSwaps = legacyDbRows,
            adblockEnabled = true,
            includeSignedInFallback = true,
            isMidroll = true,
        )

        val pairs = midroll.map { "${it.platform}/${it.playerType}" }
        assertFalse("ps5/site" in pairs)
        assertFalse("web/thunderdome" in pairs)
        assertFalse("web/embed" in pairs)
        assertFalse("web/dashboard" in pairs)
        assertFalse("web/mobile_web" in pairs)
        assertFalse("web/popout" in pairs)
        assertFalse("web/channel_home_live" in pairs)
        assertFalse("web/picture-by-picture" in pairs)
        assertTrue("Custom user entry must be preserved", "web/my_custom_player" in pairs)
        assertEquals(11, midroll.size) // 10 shortlist + 1 custom entry, zero duplicates
        assertEquals(midroll.size, midroll.map { it.key }.toSet().size)
    }

    @Test
    fun stalePs4PrerollWinner_isIgnoredOnSubsequentMidroll() {
        val ps4Key = TvAdblockBackupPolicy.BackupCandidate("ps4", "site").key
        val midroll = TvAdblockBackupPolicy.buildClassicSwapCandidates(
            savedSwaps = emptyList(),
            adblockEnabled = true,
            winnerKey = ps4Key,
            winnerIsProxy = false,
            includeSignedInFallback = true,
            isMidroll = true,
        )

        assertTrue(midroll.none { it.platform == "ps4" })
        assertEquals("android/site", "${midroll[0].platform}/${midroll[0].playerType}")
        assertTrue(midroll[0].useAuthToken)
    }

    @Test
    fun resolveSignedInBackupGQLHeaders_fallsBackCleanlyBetweenWebAndAndroidTokens_withoutDeviceId() {
        // Web-only login (common on Mobile): Android backups seamlessly fall back to Web Client-ID + Web token
        val webOnlyForAndroid = TwitchApiHelper.resolveSignedInBackupGQLHeaders(
            platform = "android",
            webClientId = TwitchApiHelper.WEB_CLIENT_ID,
            webToken = "web_tok_123",
            androidClientId = TwitchApiHelper.ANDROID_MOBILE_CLIENT_ID,
            androidToken = null,
        )
        assertNotNull(webOnlyForAndroid)
        assertEquals(TwitchApiHelper.WEB_CLIENT_ID, webOnlyForAndroid!![C.HEADER_CLIENT_ID])
        assertEquals("OAuth web_tok_123", webOnlyForAndroid[C.HEADER_TOKEN])
        assertFalse(webOnlyForAndroid.containsKey("X-Device-Id"))

        // TV-code-only login (common on Android TV): iOS backups seamlessly fall back to Android Client-ID + TV token
        val tvOnlyForIos = TwitchApiHelper.resolveSignedInBackupGQLHeaders(
            platform = "ios",
            webClientId = TwitchApiHelper.WEB_CLIENT_ID,
            webToken = "",
            androidClientId = TwitchApiHelper.ANDROID_TV_CLIENT_ID,
            androidToken = "tv_tok_456",
        )
        assertNotNull(tvOnlyForIos)
        assertEquals(TwitchApiHelper.ANDROID_TV_CLIENT_ID, tvOnlyForIos!![C.HEADER_CLIENT_ID])
        assertEquals("OAuth tv_tok_456", tvOnlyForIos[C.HEADER_TOKEN])
        assertFalse(tvOnlyForIos.containsKey("X-Device-Id"))

        // Dual login: each platform prefers its matching Client-ID + token pair
        val dualAndroid = TwitchApiHelper.resolveSignedInBackupGQLHeaders(
            platform = "android",
            webClientId = TwitchApiHelper.WEB_CLIENT_ID,
            webToken = "web_tok",
            androidClientId = TwitchApiHelper.ANDROID_MOBILE_CLIENT_ID,
            androidToken = "android_tok",
        )
        assertEquals(TwitchApiHelper.ANDROID_MOBILE_CLIENT_ID, dualAndroid!![C.HEADER_CLIENT_ID])
        assertEquals("OAuth android_tok", dualAndroid[C.HEADER_TOKEN])

        val dualIos = TwitchApiHelper.resolveSignedInBackupGQLHeaders(
            platform = "ios",
            webClientId = TwitchApiHelper.WEB_CLIENT_ID,
            webToken = "web_tok",
            androidClientId = TwitchApiHelper.ANDROID_MOBILE_CLIENT_ID,
            androidToken = "android_tok",
        )
        assertEquals(TwitchApiHelper.WEB_CLIENT_ID, dualIos!![C.HEADER_CLIENT_ID])
        assertEquals("OAuth web_tok", dualIos[C.HEADER_TOKEN])

        // Logged out: returns null so auth candidates are cleanly skipped
        assertNull(
            TwitchApiHelper.resolveSignedInBackupGQLHeaders(
                platform = "android",
                webClientId = TwitchApiHelper.WEB_CLIENT_ID,
                webToken = null,
                androidClientId = TwitchApiHelper.ANDROID_MOBILE_CLIENT_ID,
                androidToken = "   ",
            )
        )
    }
}
