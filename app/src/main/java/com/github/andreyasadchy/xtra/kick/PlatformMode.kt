package com.github.andreyasadchy.xtra.kick

/**
 * Whole-app platform mode (mobile): Twitch (existing XtraPlus UI) or Kick
 * (Kick home graph). Session-only: XtraApp resets C.UI_PLATFORM_MODE to Twitch
 * at process start, and the toolbar logo tap toggles it for the current session.
 */
enum class PlatformMode {
    TWITCH,
    KICK;

    companion object {
        fun fromPref(value: String?): PlatformMode =
            if (value.equals(KICK.name, ignoreCase = true)) KICK else TWITCH
    }
}
