# Security policy

Strata for Android has access to everything on your Strata server, so security reports are taken
seriously.

## Reporting a vulnerability

Please report vulnerabilities privately through GitHub's
[private vulnerability reporting](https://github.com/ah410/strata-android/security/advisories/new)
rather than in a public issue. Include the app version, your Android version, and steps to
reproduce. You should get a reply within a week. Once a fix is released, the advisory is published
with credit to you unless you'd rather stay anonymous.

Vulnerabilities in the Strata server belong in the [Strata repository](https://github.com/ah410/strata/security/advisories/new).

## Supported versions

Only the latest release gets security fixes.

## Scope

In scope: anything that lets someone other than you read the stored session or the files the app
handles, bypass the app lock, connect to a server whose certificate wasn't approved, make the app
act on the server without you asking, get a file out of the app's private storage, or make a
malicious file run code when it is opened or previewed.
