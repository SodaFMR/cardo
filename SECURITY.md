# Security

## Reporting a problem

Use **Report a vulnerability** on the [Security tab](https://github.com/SodaFMR/cardo/security) of this repository. The report stays private until there is a fix. Please say which app it is (Cardo or Cardo Offline), its version from Settings > About, and how to repeat the problem.

There is no paid support behind Cardo and no bounty. Only the latest version gets fixes.

## What matters most

- Something that leaves the phone and is not listed in [PRIVACY.md](PRIVACY.md).
- Something another app, a notification, a message or a web answer can make Cardo do or say.
- Something that works on a locked phone and should not.
- A message, a call or a deletion that happens without a clear yes.

## How a release can be checked

- Each release has a `SHA256SUMS` file.
- Every APK is signed with one key. Its SHA-256 fingerprint is in [`scripts/release-cert.sha256`](scripts/release-cert.sha256), and `apksigner verify --print-certs <file>.apk` prints the one of a download. If they differ, do not install it.
- Every library, plugin and test runtime is pinned to a hash in [`gradle/verification-metadata.xml`](gradle/verification-metadata.xml), and the speech libraries and models in [`artifacts.lock.json`](artifacts.lock.json).
- The build fails if an app asks for a permission outside [`gradle/privacy/`](gradle/privacy), or if its code names a way to the network outside `:net`. A check that reads names cannot see a name put together while the code runs. Cardo Offline does not depend on it, because Android gives that app no internet at all.
