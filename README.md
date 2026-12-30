# Rika Firenet Unofficial (Android)

Unofficial native Android app (Kotlin + Jetpack Compose) to control and monitor **RIKA** stoves through Rika Firenet.

It is the native rewrite of the Flutter app [RikaFirenetUnofficialApp](https://github.com/R-Gld/RikaFirenetUnofficialApp).

<p align="center">
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="docs/screenshots/stove-dark.png">
    <img src="docs/screenshots/stove-light.png" alt="Stove: room temperature, target, modes and power" width="30%">
  </picture>
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="docs/screenshots/history-dark.png">
    <img src="docs/screenshots/history-light.png" alt="History of the last 24 hours: room and flame temperatures, pellets and wood" width="30%">
  </picture>
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="docs/screenshots/consumption-dark.png">
    <img src="docs/screenshots/consumption-light.png" alt="Pellets and wood burnt per day over 30 days" width="30%">
  </picture>
</p>
<p align="center">
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="docs/screenshots/widget-dark.png">
    <img src="docs/screenshots/widget-light.png" alt="Home screen widget" width="45%">
  </picture>
</p>

## Features

- Control: on and off, target temperature or heating power, modes, heating schedule, advanced settings
- Notifications for faults, a stove offline, low temperature and service, even when the app stays closed for months
- Home screen widget
- History: temperatures, pellets and wood burnt, recorded on the phone since Firenet keeps none
- Optional lock by fingerprint, face or the code of the phone
- Renaming stoves and editing the account profile. Adding and removing stoves is done on the website
- In English, French, German, Spanish, Italian, Dutch and Danish

Android 8.0 or later.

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
git tag v2.1.0 && git push origin v2.1.0
```

The CI builds and signs the APK, then publishes the GitHub release with it. Tags are `vX.Y.Z`, or
`vX.Y.Z-alphaN`, `-betaN` or `-rcN` for a pre-release. The version of the app comes from the tag.

Signing uses these repository secrets: `SIGNING_KEYSTORE_BASE64`, `SIGNING_STORE_PASSWORD`,
`SIGNING_KEY_ALIAS` and `SIGNING_KEY_PASSWORD`.

## Disclaimer

This project is not affiliated with or endorsed by RIKA. It relies on the Rika Firenet website, which may change or
stop at any time. Use it at your own risk: it comes without any warranty, and does not replace the safety devices and
servicing of the stove.

## Diagnosing a problem

The app keeps a journal of what it did: requests, state changes of the stove, background checks, notifications, crashes. It contains no email, password, cookie or serial number, and can be shared from Settings → Diagnostic log. With a computer connected through adb, release builds included:

```sh
adb shell content read --uri content://fr.rgld.firenet.diagnostics/report
```

Debug builds use `fr.rgld.firenet.debug.diagnostics`.

## License

[MIT](LICENSE)
