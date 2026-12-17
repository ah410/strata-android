# Contributing

Thanks for helping. A few things keep the project easy to maintain.

Open an issue before starting anything large, so we can agree on the approach first. Bug fixes
and small improvements can go straight to a pull request.

Commits use single-line [Conventional Commits](https://www.conventionalcommits.org/), for example
`fix(transfers): resume uploads after the session ends`. CI checks this on every pull request.

Before opening a pull request, make sure these pass:

```sh
./gradlew testDebugUnitTest lintDebug assembleRelease
```

If you add or update a dependency, regenerate `gradle/verification-metadata.xml` as described in
the README and explain why the dependency is needed. New dependencies must be under a license
compatible with MIT and must not phone home. Every network request has to go through the shared
client in `core/network/Http.kt`, so the certificate pin and cookie rules apply to it.

If a change needs something new from the server, it belongs in Strata first; this app follows
Strata's API as described in `docs/api.md`.

By contributing you agree that your contribution is licensed under the MIT License.
