# Releasing

How a version goes from `main` to a GitHub release. Run the commands from the repository root.

You need the release keystore that `keystore.properties` points at, git commit signing set up
(the tag is signed too), and the JDK that CI builds with (`java-version` in
`.github/workflows/ci.yml`). Build releases with that same JDK, since a different one can change
the output and break reproducible builds.

## 1. Prepare the release in a pull request

On a branch, bump `versionCode` (by one) and `versionName` in `app/build.gradle.kts`. If the
release changes what the app supports, update `README.md` in the same PR. Merge it, then:

```sh
git switch main && git pull
```

## 2. Build and check the signed APK

```sh
JAVA_HOME=/usr/lib/jvm/java-21-openjdk ./gradlew clean testDebugUnitTest assembleRelease
apksigner verify --print-certs app/build/outputs/apk/release/app-release.apk | grep SHA-256
```

The certificate SHA-256 must match the one published in the README. Install the APK on a phone
and sign in to a real server before going on.

## 3. Tag and publish

```sh
git tag -s vX.Y.Z -m "Strata for Android X.Y.Z"
git push origin vX.Y.Z
cp app/build/outputs/apk/release/app-release.apk /tmp/strata-android-X.Y.Z.apk
(cd /tmp && sha256sum strata-android-X.Y.Z.apk > strata-android-X.Y.Z.apk.sha256)
gh release create vX.Y.Z /tmp/strata-android-X.Y.Z.apk /tmp/strata-android-X.Y.Z.apk.sha256 --title "Strata for Android X.Y.Z" --notes-file notes.md
```

Keep tags in the `v` plus digits and dots form, which is what F-Droid's update check reads.
Write `notes.md` outside the repository: the changes, then the APK checksum.
