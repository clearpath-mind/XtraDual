package com.github.andreyasadchy.xtra.kick

/**
 * Whole-app platform mode (mobile): Twitch (existing XtraPlus UI) or Kick
 * (Kick home graph). Persisted in prefs under C.UI_PLATFORM_MODE and switched
 * from the Accounts sheet; default is Twitch on first run / unknown values.
 */
enum class PlatformMode {
    TWITCH,
    KICK;

    companion object {
        fun fromPref(value: String?): PlatformMode =
            if (value.equals(KICK.name, ignoreCase = true)) KICK else TWITCH
    }
}
