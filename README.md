# Currencies (custom fork)

A custom fork of [sal0max/currencies](https://github.com/sal0max/currencies), maintained by
[brincowale](https://github.com/brincowale).

**Currencies** is a [simple](https://en.wikipedia.org/wiki/KISS_principle) and straightforward
currency converter. It is **not** intended to be used for realtime financial business, rather to be
a handy companion e.g. on vacations.

> This fork focuses on a single data provider and a four-currency landing screen. Compared to
> upstream, the timeline chart, historical rates, extended keypad, conversion preview, and all
> other exchange-rate providers have been removed.

<!-- logo -->
<div align="center">
   <img alt="Logo" height="200" src="art/ic_launcher/ic_launcher_foreground.svg">
</div>

## Download

- [Latest release APK](https://github.com/brincowale/currencies/releases/latest)
- Minimum Android version: **8.0** (API 26)

> This fork is not the Play Store / F-Droid release. It is signed with a different key, so
> uninstall an installed upstream version before installing this APK.

## Features

- **[ExchangeRate-API](https://www.exchangerate-api.com/)** as the only exchange-rate provider.
  - EUR is used as the base currency.
  - Around 160 currencies are supported.
  - Rates are cached until the next update announced by the API (daily on the free plan).
  - The rate date/time is shown in the phone's local timezone and time format.
  - A personal API key is required. It is **not bundled** with the app; enter it in
    **Settings → ExchangeRate-API Key**.
  - API errors appear as a red banner. Tapping it opens the API key dialog directly.
- **Four currencies at once** on the landing screen.
  - Defaults: **EUR, USD, CNY, JPY**.
  - Any row can be selected as the input row. Type on the keypad and the other three rows update
    instantly.
  - The selected currencies and the active input row are persisted.
- **Calculator** included, useful e.g. for splitting a restaurant bill.
- **Foreign transaction fee** support, enabled by default at **0.5%**.
- Material 3 design with light, dark, and OLED black themes (OLED black enabled by default).
- Ad-free and doesn't track the user.

## Screenshots

<div align="center">
   <img src="art/screenshots/fork_landing_v2.png" width="45%" alt="Four currencies with live conversions">
   <img src="art/screenshots/fork_picker_v2.png" width="45%" alt="Searchable currency picker">
   <br>
   <img src="art/screenshots/fork_settings.png" width="45%" alt="OLED black and 0.5% fee enabled by default">
</div>

### Removed from this fork

- Timeline / exchange-rate chart
- Historical rates and the date picker
- Extended keypad (`00` / `000`)
- Conversion preview in the currency picker
- All other data providers
- Provider selection UI

## Build

Requirements:

- JDK 17
- Android SDK (`compileSdk 37`, `buildToolsVersion 37.0.0`)

Debug build:

```bash
./gradlew assembleFdroidDebug
```

Release build:

```bash
./gradlew assembleFdroidRelease
```

Release signing is read from a local `secrets.properties` file (not committed):

```properties
KEYSTORE_FILE=/absolute/path/to/keystore.jks
KEYSTORE_PASSWORD=...
KEYSTORE_KEY_ALIAS=...
KEYSTORE_KEY_PASSWORD=...
```

## Upstream

Original project and full history: [sal0max/currencies](https://github.com/sal0max/currencies)

## License

Copyright 2020 Maximilian Salomon

This program is free software: you can redistribute it and/or modify it under the terms of the
GNU General Public License as published by the Free Software Foundation, either version 3 of the
License, or (at your option) any later version.

This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without
even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU
General Public License for more details.

You should have received a copy of the GNU General Public License along with this program. If not,
see [http://www.gnu.org/licenses](http://www.gnu.org/licenses/).
