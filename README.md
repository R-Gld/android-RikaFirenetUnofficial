# Rika Firenet Unofficial (Android)

Unofficial native Android app (Kotlin + Jetpack Compose) to control and monitor **RIKA** stoves through Rika Firenet.

> 🚧 Early development: login, stove status and main controls only. This is the native rewrite of the Flutter app
> [RikaFirenetUnofficialApp](https://github.com/R-Gld/RikaFirenetUnofficialApp).

## Install

Download the APK from the [releases](https://github.com/R-Gld/android-RikaFirenetUnofficial/releases).

**Coming from the Flutter app?** This is a separate app, not an update: install it, log in, then
uninstall the old one. Settings and history are not carried over.

## Development

Requires JDK 17+ and the Android SDK (platform 36).

```sh
./gradlew :core:test :app:lintDebug   # checks
./gradlew :app:installDebug           # installs next to the released app
```

`:core` holds the Firenet client and its rules in plain Kotlin; `:app` holds the Compose UI.

Changes go through pull requests. Each one gets a debug APK, in the artifacts of its CI run.

## Release

```sh
git tag v2.0.0-alpha1 && git push origin v2.0.0-alpha1
```

The CI builds and signs the APK, then publishes the GitHub release with it. Tags are `vX.Y.Z`, or
`vX.Y.Z-alphaN`, `-betaN` or `-rcN` for a pre-release. The version of the app comes from the tag.

Signing uses these repository secrets: `SIGNING_KEYSTORE_BASE64`, `SIGNING_STORE_PASSWORD`,
`SIGNING_KEY_ALIAS` and `SIGNING_KEY_PASSWORD`.

## Disclaimer

This project is not affiliated with or endorsed by RIKA.

## Diagnosing a problem

The app keeps a journal of what it did: requests, state changes of the stove, background checks, notifications, crashes. It contains no email, password, cookie or serial number, and can be shared from Notifications → Diagnostic log. With a computer connected through adb, release builds included:

```sh
adb shell content read --uri content://fr.rgld.firenet.diagnostics/report
```

Debug builds use `fr.rgld.firenet.debug.diagnostics`.

## License

[MIT](LICENSE)
