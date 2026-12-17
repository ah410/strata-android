# Architecture

One `app` module, no DI framework and no navigation library. Everything below is under
`app/src/main/kotlin/com/arceusvault/strata/`.

## Layers

`core/network` builds the one `OkHttpClient` the whole app uses. `Http.kt` holds the origin parser,
the cookie jar that keeps only `__Host-strata` for the configured origin, and the interceptor that
adds `X-Strata: 1` and blocks redirects or other origins. `CertTrust.kt` does trust-on-first-use
pinning of the server's public key, and `PrivateNetworkDns.kt` implements "Local network only".
The API, image loading (Coil) and media playback (Media3) all share this client, so none of them
can skip the pin.

`core/security` holds `Vault.kt` (the Keystore-encrypted session store), `DeviceAuth.kt` (the
fingerprint or PIN prompt) and `SafeName.kt` (cleans file names from other apps before upload).

`data` talks to Strata. `StrataApi.kt` has one function per endpoint (see `docs/api.md`),
`SessionManager.kt` is the state machine from "no server" through connect, sign in, lock and
ready, and `Settings.kt` stores preferences as JSON in the app's no-backup folder. `transfer/` has
the upload and download engines, the queue in `Transfers.kt` and the foreground service that keeps
them alive. `Jobs.kt` polls server jobs.

`pdf` renders PDF pages in `PdfRenderService`, which runs as an isolated process. The app sends it
a file descriptor over AIDL and gets bitmaps back.

`ui` is Compose. `AppRoot.kt` picks the screen for the session state and draws the bottom bar or,
from 600 dp wide, the navigation rail. `Nav.kt` is a small back stack of `Screen` values, and
`Ui.kt` exposes the container to composables through `LocalUi`. Screens live in `auth`, `browser`,
`viewer`, `editor`, `screens` and `share`, and shared pieces in `components`. Each screen keeps a
plain model class with Compose state for what it shows.

`StrataApp.kt` creates everything once in `AppContainer`, and `MainActivity` and `ShareActivity`
are the two entry points.

## Where to change things

| To change | Look in |
|---|---|
| colours, fonts, shapes | `ui/theme/Palette.kt`, `ui/theme/Theme.kt` |
| which actions a file gets | `actionsFor` in `ui/browser/BrowserScreen.kt` |
| which viewer opens a file | `openWith` in `ui/browser/BrowserModel.kt` |
| upload chunk size or parallel uploads | `UploadEngine.kt`, `PARALLEL` in `Transfers.kt` |
| lock timeout choices, defaults | `SettingsScreen` in `ui/screens/SettingsScreens.kt`, `Prefs` in `Settings.kt` |
| a new endpoint | `StrataApi.kt`, its models in `Models.kt`, and `docs/api.md` |
| a new screen | a `Screen` in `Nav.kt` and a branch in `ScreenFor` in `AppRoot.kt` |

## Things that are deliberate

The passphrase is a `CharArray` that is wiped after use, and it is never stored. The vault
holds the cookie and nothing else. Session work that must finish even if the screen
changes runs in the app scope (`SessionManager.detached`), because a composable's scope is cancelled
as soon as its state flips.

"Open in another app" copies the file into `cache/open/`, the only folder the `FileProvider` can
serve, and that folder is emptied on every lock, sign-out and start. Nothing else is written
outside the app's private storage except where you pick a location yourself.

Release builds strip `Log` calls with R8 (`app/proguard-rules.pro`), so a log line in the code
never reaches a release device.

## Tests

`app/src/test` runs on the JVM. `data/FakeStrata.kt` is a MockWebServer over TLS that implements
sign-in, the CSRF header check and the upload protocol, and can drop connections or return 413 to
exercise resume. `ui/preview/Previews.kt` has Compose previews of the shared components in light
and dark; whole screens are on the design board.
