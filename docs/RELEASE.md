# Building a release APK

Release settings live in `local.properties` at the repo root. Git ignores that file, so keys and passwords never get committed.

## Relay address

```
sightline.relayUrl=https://<your-relay>.run.app
sightline.relayToken=<the token stored in Secret Manager as sightline-relay-token>
```

A release build stops with a clear message if `sightline.relayUrl` is:
- missing,
- the emulator's host (`10.0.2.2`),
- this computer (`localhost`, `127.x`, `0.0.0.0`, `[::1]`), or
- not `https://`.

Debug builds accept any address, so `http://10.0.2.2:8787` still works with a local relay.

## Signing

The project never creates or stores a signing key. To sign a release, make your own keystore (for example with `keytool -genkeypair`), keep it outside the repo, and add:

```
sightline.signing.storeFile=/absolute/path/to/release.keystore
sightline.signing.storePassword=...
sightline.signing.keyAlias=...
sightline.signing.keyPassword=...
```

If any of the four is missing, or the keystore file isn't there, the release build stops with an error naming the missing setting (never its value).

## Build

```
./gradlew :app:assembleRelease
```

The APK is written to `app/build/outputs/apk/release/`.
