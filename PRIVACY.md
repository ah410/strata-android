# Privacy

Strata for Android collects nothing. It has no analytics, crash reporting, advertising or tracking
code, and it doesn't use Google Play services.

The app only connects to the Strata server you set up. It sends it the requests needed to show
your files and carry out what you ask, and nothing goes anywhere else. The developer never sees
your server address, your passphrase or your files.

On the phone the app stores the server address, the pinned certificate's public key fingerprint
and your settings. If "Stay signed in" is on, it also stores the session cookie, encrypted in the
Android Keystore and only readable right after you unlock with your fingerprint or device PIN.
Your passphrase is never stored. Files you view are held in memory or in a temporary folder that is
emptied whenever the app locks, and files you save go only where you choose. The app's data is
excluded from Android backups and device transfers. Uninstalling the app, or choosing "Forget this
server", deletes what it stored.

Questions about this policy can be raised as an issue at https://github.com/ah410/strata-android/issues.
