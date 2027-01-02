# XtraDual — Kick implementation notes

XtraDual = [XtraPlus](https://github.com/razeNFR/XtraPlus) (Twitch, Android TV & Mobile)
with a separate native **Kick** section (mobile first; TV later), ported from
[Xtra-Kick](https://github.com/tibor1234567895/Xtra-Kick). AGPL-3.0 throughout.

## What's implemented

| Area | Where | Notes |
|---|---|---|
| Browse | Shared Twitch fragments + Kick paging sources (`kick/datasource/KickPagingSources.kt`, `kick/KickUiMapper.kt`) | Same toolbar/tabs/cards as Twitch; Popular/Games/Following/Search/category pages switch data source by platform mode. Live streams (`kick.com/stream/livestreams/en`), categories (`kick.com/api/v1/subcategories`), website search (`kick.com/api/search`) |
| Playback | Shared `PlayerFragment` via `PlayerRepository.loadStreamPlaylistUrl` Kick branch | Media3/ExoPlayer HLS from the signed `playback_url` (`kick.com/api/v2/channels/{slug}`), fetched fresh on load. Signed URLs are never logged/stored. Twitch stream-info/adblock/DVR paths are skipped in Kick mode |
| Channel page | Shared `ChannelPagerFragment` (About + Videos + Chat tabs in Kick mode) | Same header/follow UI fed by Kick channel data; follow toggles the local Kick follow list. Videos tab lists Kick past streams from the v1 channel videos endpoint (`web.kick.com/api/v1/channels/{id}/videos`, per-video thumbnails) and plays them in the shared player (signed URL resolved fresh from `POST web.kick.com/api/v1/stream/{uuid}/playback`). Clips/schedule tabs remain hidden in Kick mode |
| Chat read | `kick/chat/KickCentrifugoChatWebSocket.kt` | Centrifugo (Pusher replacement, Oct 2026): guest-JWT negotiation via `web.kick.com/api/v1/realtime/...`, `Origin: https://kick.com`, subscribe/ping-pong/refresh lifecycle. Recent history via `api/v2/channels/{id}/messages` |
| Chat send | `kick/api/KickOfficialApiClient.kt` | Official `POST api.kick.com/public/v1/chat` (`chat:write` scope), emote tokens `[emote:id:name]` rendered from `files.kick.com/emotes/<id>/fullsize` |
| Login | `kick/ui/KickLoginActivity.kt`, `kick/auth/*` | OAuth 2.1 PKCE (S256, `https://localhost/callback`), scopes `user:read chat:write events:subscribe`. Code exchange/refresh/revoke/introspect go through the Xtra-Kick OAuth backend (Node) — the Kick `client_secret` lives only there. Tokens stored AES-GCM encrypted (AndroidKeyStore) |
| Follows | `kick/follows/KickFollowStore.kt` | Local follows (JSON in private prefs; deliberately outside the Twitch Room DB so no migration risks Twitch data). Following row in Kick home + follow button in player |
| Notifications | `kick/follows/KickLiveCheckWorker.kt` | WorkManager poll every 15 min (online), notifies once per new stream (keyed by livestream created_at/id) |
| Entry point | Accounts sheet platform selector | Tap the account avatar → choose **Twitch** or **Kick** at the top of `MobileAccountSheet`. Selection persists (`C.UI_PLATFORM_MODE`); both modes share the same nav graph/bottom tabs/toolbar/player — only data sources and chat backend switch. Mobile only; TV accounts untouched. Twitch deep links in Kick mode auto-switch back to Twitch |
| Settings | Shared `SettingsActivity` | Same settings screens in both modes. In Kick mode Twitch-only entries are hidden (adblock/proxies/API tokens/DVR/VOD, Twitch chat transport) and a Kick category appears (account status, follows count, live-notification toggle, switch-to-Twitch) |

Data models and parsing utils are ported verbatim from Xtra-Kick (package remapped,
Hilt stripped); unit tests live in `app/src/test/.../kick/` (chat parser, Centrifugo
channel names, channel/livestream parsing, follow-key normalisation).

## Not yet / limitations

- **Kick login needs build secrets** (below). Without them the app builds and
  Kick browsing/watching/chat-reading work anonymously; login/send are disabled gracefully.
- No account-level follow sync/import (official API has no followings list; Xtra-Kick
  uses a WebView session scrape — candidate for a later phase).
- No Amazon IVS low-latency player (Media3 only), no multi-view, VOD/clip browsing,
  downloads, rewards/drops, or Cast for Kick yet.
- No Kick UI on Android TV yet (mobile section first).
- Token refresh on send: the official-API client uses the stored access token as-is;
  automatic refresh-before-send lands with the account-sync phase.
- Unofficial Kick website/realtime endpoints can change without notice (see
  Xtra-Kick's `docs/KICK.md` lineage in kicksdk). Breakages should surface as
  empty/error states in the Kick section, never affect Twitch.

## Enabling Kick login (maintainer-hosted backend)

Default backend base URL is `https://kickauth.tiborlaszlo.ovh` (Xtra-Kick's).
That backend uses **its own** Kick developer app credentials and HMAC secret
server-side, so a build can only log in if its `KICK_CLIENT_ID` matches the
backend's app and its `KICK_OAUTH_BACKEND_HMAC_SECRET` matches that backend —
i.e. the values baked into the official Xtra-Kick release APK. Provide them as
**GitHub repo secrets** (for CI builds) or in a git-ignored root `.env` (see
`.env.example`); never commit them. The `client_secret` must never appear in
the APK or this repo.

To use your **own** Kick developer app instead, self-host
[Xtra-Kick-OAuth-Backend](https://github.com/tibor1234567895/Xtra-Kick-OAuth-Backend)
(set `KICK_CLIENT_ID`/`KICK_CLIENT_SECRET`, `ALLOWED_REDIRECT_URIS=https://localhost/callback`,
`APP_HMAC_SECRET`), register `https://localhost/callback` as the redirect URI in
Kick's developer dashboard, and point `KICK_OAUTH_BACKEND_BASE_URL` at your deployment.

## Build (CI-only)

No local build is required: pushes to `main` run GitHub Actions
(`testDebugUnitTest` + `assembleDebug` + `assembleRelease`, APK artifacts uploaded;
version tags publish a GitHub Release via the release workflow).
