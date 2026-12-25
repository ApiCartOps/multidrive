<p align="center">
  <img src="assets/banner.svg" alt="MultiDrive" width="520">
</p>

<p align="center">
  <img alt="Platform" src="https://img.shields.io/badge/platform-Android-3DDC84">
  <img alt="Language" src="https://img.shields.io/badge/kotlin-2.4-7F52FF">
  <img alt="Min SDK" src="https://img.shields.io/badge/minSdk-26-0B57D0">
</p>

An Android app for working with several Google Drive accounts in one place.

**[multidrive.junkwebhosting.net](https://multidrive.junkwebhosting.net)** — product page

<p align="center">
  <img src="assets/product-demo.gif" alt="MultiDrive product tour" width="280">
</p>

## Features

- Add any number of Google accounts, and see each one's storage plus the combined total
- Browse folders, upload, download, rename, create folders, move to trash
- Search file names across all accounts at once
- Copy a file from one account to another (Docs, Sheets and Slides stay editable)
- Manage the files on the phone (the Phone screen): browse internal storage and SD cards, open, share,
  create folders, rename, copy, move, delete, select several, and upload to any account
- Switch screens and accounts from a side panel. It slides in on a phone, and on a wide screen it
  stays open and its edge can be dragged to resize it
- Reorder the dashboard cards by their grips
- Long-press a file and drag it onto a folder to move it
- Animated splash screen on launch, on every supported Android version

Access tokens come from Google Play services and are never stored by the app.

## Google Cloud setup (required once)

Google blocks Drive access until the app is registered to you.

1. Create a project at <https://console.cloud.google.com/>.
2. Under **APIs & Services > Library**, enable **Google Drive API**.
3. Under **Google Auth Platform**, set up the consent screen with audience **External**, leave it in
   **Testing**, and add every Google account you want to use as a **test user**.
4. Under **Data access**, add the scope `https://www.googleapis.com/auth/drive`.
5. Under **Clients**, create an **Android** client with package name `app.multidrive` and the SHA-1
   of your signing key. For debug builds, after the first build:

   ```powershell
   keytool -list -v -keystore "$env:USERPROFILE\.android\debug.keystore" -alias androiddebugkey -storepass android -keypass android
   ```

No client ID or secret goes into the code. Google matches the app by package name and SHA-1.

## Build

Needs JDK 17 or newer, Android SDK platform 37.2 and Gradle 9.9. Android Studio provides all three.

```powershell
.\gradlew.bat :app:testDebugUnitTest :app:assembleDebug
```

On this PC the tools are in `D:\Android\build-env`. Set these first in each new PowerShell window:

```powershell
$env:JAVA_HOME = 'D:\Android\build-env\jdk\jdk-21.0.13.1+2'
$env:GRADLE_USER_HOME = 'D:\Android\build-env\gradle-home'
$env:JAVA_TOOL_OPTIONS = '-Djavax.net.ssl.trustStoreType=Windows-ROOT'
```

The last line makes Java trust the Windows certificate store, which downloads on this PC need.

The APK is written to `app/build/outputs/apk/debug/app-debug.apk`. The phone needs Android 8.0 or
newer with Google Play services.

## Release build & Play Store

To build a signed release (`.apk` or the `.aab` Play Store requires), copy
`keystore.properties.example` to `keystore.properties` and fill in your own
upload key (instructions are in that file). `keystore.properties` is
gitignored — it, and the keystore file it points at, must never be committed.

```powershell
.\gradlew.bat :app:bundleRelease
```

Without `keystore.properties` the release build still compiles (useful for
checking that R8 shrinking/minification doesn't break anything) but produces
an unsigned, uninstallable artifact.

Before submitting to Google Play:

- **Privacy policy URL.** `PRIVACY_POLICY.md` is ready to host; Play Console
  requires a public URL for it (this repo is private, so that file itself
  won't serve as one — publish it via GitHub Pages, a gist, or any page you
  control).
- **Data safety form.** Answer it from `PRIVACY_POLICY.md`'s "What the app
  accesses" / "What MultiDrive does not do" sections — in short: no data
  collected or shared, Drive access token handled on-device only.
- **Permissions declaration.** The Phone screen's `MANAGE_EXTERNAL_STORAGE`
  permission needs Play's separate "All files access" permissions
  declaration form (file manager use case) before the listing can go live.
- **OAuth consent screen.** Must move from Testing to "In production" in
  Google Cloud Console. Because the Drive scope is a restricted scope,
  Google requires an app verification review (and, depending on user count,
  a CASA security assessment) before production use — start this well ahead
  of a launch date, it can take days to weeks.
- **Store listing copy** is drafted in `store-listing.md`.
- Bump `versionCode` (and usually `versionName`) in `app/build.gradle.kts`
  for every new release you upload.

## Limits

- While the consent screen is in Testing, Google expires access after 7 days and asks you to approve
  it again. Publishing the app with the full Drive scope requires Google's verification.
- One transfer runs at a time, and it can be cut off if Android closes the app in the background.
- Folders can't be downloaded or copied between accounts.
- Google limits the export of Docs, Sheets and Slides to 10 MB.
- Shared drives and "Shared with me" aren't browsable. Search can find files shared with you.
- The Phone screen needs "All files access". Google Play allows that permission only for some kinds of
  app, file managers among them, and reviews the request. Deleting on the phone is permanent.
- Files uploaded from the Phone screen go to the top of My Drive. Folders can't be uploaded.
