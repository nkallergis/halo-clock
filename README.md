# Halo Clock

An Android home screen widget: 24-hour time, date and battery percentage inside a ring that empties
as the battery drains. Colors follow the wallpaper unless you choose your own. Needs Android 12 or newer.

![The widget on a home screen at 62% and at 14% battery, where the ring turns red](docs/home-screen.png)

**[Download the latest APK](https://github.com/nkallergis/halo-clock/releases/latest)**, open it on the phone
and allow installing from that source when asked.

## Features

- Open the app to style the widget. The preview sits on your real wallpaper. All widgets share one style.
- Pick colors from your wallpaper's most prominent ones, with a magnifier over a screenshot of your home
  screen, with sliders or as a hex code.
- A bolt shows while charging, and a double bolt while quick charging. It sits next to the percentage, or on
  the ring at 12 o'clock if you hide the percentage.
- Tap the widget to open your alarms.
- Give the ring a glow, from none to strong.
- The ring changes to a warning color at a battery level you choose.

![Automatic colors on dark, sand and green wallpapers, and a custom style](docs/styles.png)

<img src="docs/settings.png" width="320" alt="The settings screen, with a live preview above the style options">

<img src="docs/glow.png" width="320" alt="The widget with a glowing ring">

<img src="docs/colors.png" width="480" alt="The color picker with wallpaper colors, and the magnifier over a home screen screenshot">

## How it updates

The time and date tick by themselves in the launcher, so they stay exact with no background work.
Battery level and wallpaper colors refresh about every 10 to 20 minutes while the phone is awake,
and whenever you tap the widget or leave the settings screen. While charging, the level stays current. There is no permanent notification.

Fonts are limited to those built into Android, because launchers won't load fonts from other apps.

## Building

Needs JDK 17+ and the Android SDK (platform 36).

    ./gradlew testDebugUnitTest assembleRelease

To sign the release, create `keystore.properties` in the project root (it is ignored by git):

    storeFile=/path/to/halo-clock-release.jks
    storePassword=...
    keyAlias=haloclock
    keyPassword=...

Updates must be signed with the same key as the installed app.

## Releases

Every code change on `main` is tested, built, signed and published by
[a GitHub Actions workflow](.github/workflows/release.yml), with an APK named after its version, such as
`halo-clock-1.0.7.apk`. The last number is the workflow's run number.

Signing uses two repository secrets: `KEYSTORE_PASSWORD`, and `KEYSTORE_BASE64`, which is the keystore file
encoded with `base64`.
