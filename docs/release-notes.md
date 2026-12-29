# XtraDual 1.3.10-dual

XtraDual combines XtraPlus (Twitch, Android TV & Mobile) with native Kick support in one app.

### Fixes
- Fixed the in-app updater offering an **XtraPlus** update: it was still checking the upstream XtraPlus releases (newer version numbers than XtraDual's), even though the XtraPlus APK is a different app without Kick. Update checks now use the XtraDual releases on GitHub, and an update URL stored from XtraPlus is migrated automatically on first launch. The TV update dialog and About GitHub link also point at XtraDual now.
- Note for users on 1.3.9-dual or older: those builds still have the old updater and may offer an “XtraPlus %s is available” prompt with a higher version number. Ignore that prompt (installing it would add a separate XtraPlus app without Kick) and install this XtraDual 1.3.10-dual APK manually instead — your settings and accounts are kept, and updates work normally from then on.

### Install
- **Direct APK**: download the APK below and install it over the previous version — your settings and accounts are kept.
