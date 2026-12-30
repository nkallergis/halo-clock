# Halo Clock

An Android home screen widget: 24-hour time, date and battery percentage inside a ring that empties
as the battery drains. Colors follow the wallpaper unless you choose your own. Needs Android 12 or newer.

- Open the app to style the widget. The preview sits on your real wallpaper. All widgets share one style.
- Tap the widget to open your alarms.
- The ring changes to a warning color at a battery level you choose.

## How it updates

The time and date tick by themselves in the launcher, so they stay exact with no background work.
Battery level and wallpaper colors refresh about every 10 to 20 minutes while the phone is awake,
and whenever you tap the widget or leave the settings screen. There is no permanent notification.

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

## Automatic releases

`ci/release.yml` is a GitHub Actions workflow that tests, builds and signs every code change on `main`
and publishes it as a release with an APK named after its version, such as `halo-clock-1.0.7.apk`.
The last number is the workflow's run number. To turn it on:

1. Under Settings > Secrets and variables > Actions, add `KEYSTORE_PASSWORD` and `KEYSTORE_BASE64`.
   The second is the output of `base64 -w0 halo-clock-release.jks` (macOS: `base64 -i halo-clock-release.jks`).
2. Move the file to `.github/workflows/release.yml`.
