<div align="center">

# Strata for Android

### A native client for Strata, the self-hosted file manager

**Browse, open, edit, upload and download the files on your Strata server from your phone.**

[![CI](https://img.shields.io/github/actions/workflow/status/ah410/strata-android/ci.yml?branch=main&style=flat-square&label=CI)](https://github.com/ah410/strata-android/actions/workflows/ci.yml)
[![MIT license](https://img.shields.io/badge/license-MIT-D8C07A?style=flat-square)](LICENSE)
[![Android 12+](https://img.shields.io/badge/Android-12%2B-3DDC84?style=flat-square&logo=android&logoColor=white)](#building)
[![Kotlin and Compose](https://img.shields.io/badge/Kotlin-Jetpack_Compose-7F52FF?style=flat-square&logo=kotlin&logoColor=white)](#building)
[![Built with Claude Opus 5.5](https://img.shields.io/badge/built_with-Claude_Opus_5.5-D97757?style=flat-square&logo=anthropic&logoColor=white)](https://www.anthropic.com/claude)
[![No trackers](https://img.shields.io/badge/trackers-none-16181A?style=flat-square)](PRIVACY.md)

</div>

Strata for Android talks to [Strata](https://github.com/ah410/strata) over the same HTTPS API its
web interface uses, so nothing has to change on the server. It makes no network connections other
than to your server, and it has no analytics, ads, crash reporters or Google Play services.

Like Keel, this app was built with Claude Opus 5.5 in Claude Code, with me directing the work and
testing it against my own server.

Strata is for files. Photos and videos from your camera belong in something like Immich, so this
app doesn't do camera backup.

## Features

Everything the web interface does is here. You can browse folders as a list or a grid with
thumbnails, sort, search below any folder, and keep favorites and recent files. Files can be
renamed, moved, copied, deleted to the trash with Undo, compressed, extracted and checksummed.
Images, PDFs, video, audio and office documents open in the app, text and Markdown files can be
edited, and spreadsheets can be edited cell by cell while Strata recalculates them and keeps their
formulas and styles. Storage shows capacity, what is using it and duplicate files. Trash and
version history let you restore earlier copies.

Uploads are resumable. They keep running in the background with a notification, survive dropped
connections and continue after you sign in again if the session ended. You can also share files
from any other app straight into a Strata folder. Downloads go wherever you choose through
Android's file picker, and resume if interrupted.

## How it protects your files

The connection is always HTTPS. A certificate signed by a public authority is checked the normal
way. Strata's own self-signed certificate is shown to you once, with its SHA-256 fingerprint to
compare against the one Strata prints in its logs, and then pinned. A different certificate later
is a hard stop with a warning, never a silent re-trust. User-installed CAs are ignored. An optional
"Local network only" mode refuses any address that resolves to a public IP.

Your passphrase is used once to sign in and never stored. If you keep "Stay signed in" on, only
the session cookie is kept, encrypted with an AES-256-GCM key in the Android Keystore (StrongBox
when the phone has one) that works only for 30 seconds after you unlock with your fingerprint or
device PIN. Strata's sessions live in server memory, so a server restart or the 7 day limit signs
you out regardless.

The app locks when it starts and after a minute in the background (configurable), and locking
deletes any temporary copies of opened files. Screenshots and recent-apps previews are blocked and
Android backups are turned off. PDFs are rendered in an isolated process that has no network or
file access, there is no WebView anywhere, and links in documents aren't clickable. The only way a
file leaves Strata is when you choose "Save to device" or "Open in another app", and the latter
asks first.

`INTERNET` and `USE_BIOMETRIC` are always used. `POST_NOTIFICATIONS` and the data sync foreground
service permissions are only for transfer progress. The app asks for no storage permission: files
come and go through Android's own pickers.

See [SECURITY.md](SECURITY.md) to report a vulnerability and [PRIVACY.md](PRIVACY.md) for what the
app stores.

## Connecting

Enter the address you open Strata at in a browser, for example `https://nas.local:30533` or a
Tailscale name. If Strata's allowed hosts setting doesn't include that hostname the app says so;
IP addresses always work. On a fresh Strata install the app asks for the setup code from the
server's logs and lets you choose the passphrase.

## Building

You need the Android SDK with platform 37 and JDK 21 (Android Studio's bundled JBR works). Open
the folder in Android Studio and run the `app` configuration, or from a shell:

```sh
./gradlew assembleDebug        # app/build/outputs/apk/debug/app-debug.apk
./gradlew testDebugUnitTest    # unit tests, including a fake Strata server over TLS
./gradlew lintDebug            # Android lint
./gradlew assembleRelease      # signed if keystore.properties exists, otherwise unsigned
```

Release signing reads `keystore.properties` from the project root (`storeFile`, `storePassword`,
`keyAlias`, `keyPassword`), which is gitignored. After changing dependencies, regenerate the
checksums with
`./gradlew --write-verification-metadata sha256 help assembleDebug assembleRelease testDebugUnitTest lintDebug`
and review the diff.

For UI work, `./gradlew assembleDebug -PallowScreenshots` builds a debug APK without
`FLAG_SECURE` so `adb exec-out screencap` works. [docs/architecture.md](docs/architecture.md)
explains where things live and what to change for common adjustments, and
[docs/api.md](docs/api.md) documents the parts of Strata's API the app relies on.

## Contributing

Issues and pull requests are welcome. See [CONTRIBUTING.md](CONTRIBUTING.md).

## License

MIT, the same as Strata. The app bundles IBM Plex Sans and IBM Plex Mono under the SIL Open Font
License 1.1 (texts in `app/src/main/assets/licenses`).
