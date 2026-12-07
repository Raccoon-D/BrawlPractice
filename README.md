# Brawl Practice 0.2.0
Unofficial experimental visual prototype for permitted bot practice only. No automated input, game memory access, APK modification, hidden entities, or anti-cheat bypass. The app cannot distinguish bot and online sessions; use only when the game permits it. Do not bypass system or game restrictions. Capture is consent-based and processed locally, not saved or transmitted.

Features: collapsible purple menu, visible HUD color-based rough character boxes, constant-velocity estimate, speed and delay sliders. Values are screen-space assumptions, not verified game statistics. Actual Brawl Stars detection, Android build, and phone operation are unverified.

## Build
Actions → Android APK. Push builds a debug APK artifact and runs synthetic detector checks. The debug APK is a test build, not the stable update channel.

## In-app updates
The updater requests Releases from the private Raccoon-D/BrawlPractice repository. For a private repository enter a fine-grained read-only token restricted to this repo (Contents: Read) in the app's access dialog. The token is encrypted locally by Android Keystore; do not send it in chat. Network requests are for the update channel only. The updater compares version code, downloads a release APK, checks package and signing certificate and optional SHA-256 digest, and opens the Android installer for user confirmation. No silent installation.

## First signed release
Create and back up a signing keystore securely. Configure repository Actions secrets SIGNING_STORE_B64, SIGNING_STORE_PASSWORD, SIGNING_KEY_ALIAS, SIGNING_KEY_PASSWORD. Never commit a private signing key or token. Run Android APK manually with publish enabled. Install that signed release first. For future releases increase versionCode and versionName in app/build.gradle and use the same signing key. The updater cannot replace an APK signed with a different certificate. In-app updates and signing workflow are untested on a device.
