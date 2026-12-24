# XtraDual 1.3.9-dual

XtraDual combines XtraPlus (Twitch, Android TV & Mobile) with native Kick support in one app.

### Kick now uses the same UI as Twitch
- Selecting **Kick** in the Accounts sheet switches the data source only — the same toolbar, bottom tabs, stream/game cards, player, chat panel and Settings screens are used in both modes. There is no separate Kick screen or tab anymore.
- Popular, Games, Following, Search and category pages show Kick content in Kick mode (Saved tab hidden until Kick bookmarks land).
- The shared player plays Kick streams with live chat (Centrifugo), Kick emotes, and chat sending when logged in via Kick OAuth. Follow button follows Kick channels locally, with live notifications.
- Unified Settings: Twitch-only options (adblock, proxies, API tokens, DVR/VOD, Twitch chat transport) are hidden in Kick mode, and a Kick section shows account status, follows, the notification toggle and Switch-to-Twitch.

### Fixes
- Fixed Kick video cards showing no date: the Kick API returns space-separated UTC timestamps (“2026-12-22 21:06:37”) that the shared card date parser rejected, while Twitch returns ISO-8601. Kick dates are now normalized to ISO-8601 when mapped to the shared video/stream models (with the nested video `created_at` as a fallback), so Kick VOD cards show their date like Twitch ones.
- Fixed Following for guests (signed out) on Twitch: the live ring/badge in Following channels and the Following Videos list were empty because both fallbacks relied on Helix calls that need a login token. Live status now comes from the public GQL users-by-login query (the same one Following Streams uses signed out), and Following Videos loads each locally followed channel's videos through the public GQL user-videos query. One failing channel no longer empties the whole Videos list, and if every source fails the screen now shows an error instead of a silent empty list.
- Fixed a possible duplicate row in Following channels with live-first sorting: a live channel matched by login (whose live entry carries a different id) could also appear again in the offline section. Append pages use the same matched-row set, so live channels no longer reappear offline on later pages.
- Following Videos / live-ring fallbacks (GQL failure or empty page → Helix, account follows vs. local follows signed out, Helix duration parsing and sorting) are now covered by unit tests, and the dead Videos-tab gating left over from those fixes is removed (behavior unchanged: the Videos tab is always available when enabled).

- Kick streams now show real viewer counts and thumbnails (the previous browse endpoint returned 0 viewers and its thumbnails were rejected by a cache-buster parameter).
- Player info order is now title first, then channel name, then category.
- Kick mode now uses the Kick green accent colour throughout the app.
- Fixed Kick follows: following from the player, long-press actions and category cards now follow locally on Kick (no longer follows a Twitch account).
- Tapping a channel now opens its channel page in both modes: in Kick mode the same channel page shows Kick info (About + Videos + Chat tabs) with a working local Follow button, instead of a Twitch page that does not exist for Kick users.
- Fixed: followed Kick channels open the channel page (no more “No live Kick streams right now” toast), Start-on-Following is honoured in Kick mode, and the player title is now the prominent line above the channel name.
- Following Videos tab now shows on both platforms (Twitch followed videos; Kick shows recent VODs from followed channels), and the Twitch live ring in Following channels is fixed (live-state changes now rebind the rows, with a Helix fallback when GQL live data is unavailable).
- Fixed Twitch Following Videos staying empty when the GQL followed-videos query fails (e.g. web-only login): it now falls back to Helix videos from followed channels. Twitch live ring also fixed for later pages and via live info now included in the followed-users query itself.
- More Twitch fixes: Following Videos also falls back when the GQL page is empty, the live ring now counts both the stream flag and viewer count (and matches live entries by login as well as id).
- Guest stability: Following in Twitch no longer fails when not logged in (a last-broadcast request could abort the whole list).
- Following Videos now also works signed out: locally followed Twitch channels feed the list (their public videos via Helix), and the Videos tab is always available when enabled in the tab settings. With a Twitch login, your account follows are used instead. Kick follows are local, so Kick mode works signed out.

### Install
- **Direct APK**: download the APK below and install it over the previous version — your settings and accounts are kept.
