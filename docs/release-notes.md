# XtraDual 1.6.0-dual

XtraDual combines XtraPlus (Twitch, Android TV & Mobile) with native Kick support in one app.

### Logo switch fixed; app always starts on Twitch
- Fixed tapping the logo at the top-left not switching platform (the tap was sent to the wrong context and silently dropped). The header now also shows a Twitch/Kick pill — purple for Twitch, green for Kick — next to the screen name so the current platform is always visible.
- The platform choice is no longer remembered across restarts: **the app always opens on Twitch**, and tapping the logo switches to Kick (or back) for that session only.
- Settings cleanup for guest mode: the API Tokens screen (token/client-ID pasting) and its entry are removed — the app runs as guest with built-in client IDs — and the Twitch VOD-history sync toggle is removed (it only ever worked signed in). Chat now shows a small “Read-only chat (guest mode)” hint where the message bar used to be.
- The updater still checks the XtraDual releases on GitHub. If you are coming from 1.3.9-dual or older, ignore any “XtraPlus update” prompt from those builds and install this APK manually once — your settings and local follows are kept. If you were signed in before 1.5.0, you are signed out (guest-only by design).

### Install
- **Direct APK**: download the APK below and install it over the previous version — your settings and local follows are kept.
