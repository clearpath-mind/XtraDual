# XtraPlus 1.4.28

### New Options (Mobile)
- **Toggle Double-Tap Sides to Rewind / Fast-Forward**:
  - Now **off by default** in **Settings → Player buttons**, so double-tapping anywhere on the video in landscape mode only toggles chat again. Enable it anytime if you prefer YouTube-style left/right double-tap seeking.
- **Show / Hide Side Seek Buttons (`-30` / `-10` / `+10`)**:
  - New toggle in **Settings → Player buttons** (enabled by default) so you can hide the on-screen skip labels for an even cleaner player overlay, independently of double-tap seeking.
- **Optional Swipe Controls for Brightness & Volume**:
  - New toggle in **Settings → Player** (**off by default**): swipe up/down on the left side of the video to adjust player brightness and on the right side to adjust media volume (works in both portrait and landscape with an on-screen percentage bar), while swiping down in the center still minimizes the player.
- **Optional "Continue watching" Row in Following → Videos**:
  - New toggle in **Settings → Interface** (**off by default**): displays a horizontally scrollable row of in-progress VODs (with progress bar, remaining time, and quick actions) at the top of **Following → Videos** that scrolls away naturally with the list in both portrait and landscape.

### Bug Fixes (Mobile)
- **No More Stale Paused Stream on App Relaunch**:
  - Fixed an issue where force-closing the app, swiping it from Recents, or letting Android close it in the background would reopen the previous stream paused on the next launch. Background audio, PiP, Cast, and active notification taps continue to work as expected.

### Install
- **Direct APK**: Download the 1.4.28 APK below and install it over the previous version — your settings and account are kept.
- **Android TV / Fire TV (Downloader app)**: Enter code **`8750269`** (or `aftv.news/8750269`) to always download the latest release automatically.
