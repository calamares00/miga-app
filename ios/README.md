# Miga for iPhone

The Android app's screens and data on iPhone and iPad. It opens in the simulator and is built for
a real iPhone, unsigned: that `.ipa` goes with each release, and no store has it (see
[docs/iphone.md](../docs/iphone.md) for how to install it and what differs from Android). It is a separate Gradle build, so the Android builds never touch it.

- `../shared/`: the code both apps share, which is nearly all of it. This build compiles it from the
  same files.
- `shared/`: what is written only for this app: where its texts and data are (`IosServices`,
  `AppLocale`) and the entry point from Swift (`MigaIosApp`).
- `iosApp/`: the Xcode project, and a UI test that walks through the app. The permission texts are in
  `Info.plist` (English) and `Miga/*.lproj/InfoPlist.strings`; the icon and the start screen in
  `Miga/Assets.xcassets` (the icon is the Android one, drawn at 1024 px); what Apple asks about
  privacy in `Miga/PrivacyInfo.xcprivacy`.

The version is the Android app's: `bundleContent` copies it from `app/build.gradle.kts` for Xcode
(`iosApp/Version.xcconfig`).

Not here yet: widgets, the share extension, notices of the app's own (a failed backup, a finished
job of the assistant). The automatic backup goes to a folder chosen in Files, kept as a bookmark;
it and the sync with the servers run when the system gives the app a turn in the background
(`BackgroundWork`, never in the simulator), and the backup also when one is owed as the app opens.
Reading codes with the camera and dictation are written but only tried in the simulator, which has no
camera or microphone. The sound of a video (a recipe only told aloud) is taken out with
AVFoundation, as it is; the tests do it with a tiny video, no real post has been tried.

## Build

Kotlin compiles on any system; linking, the simulator and the tests need a Mac (see
`.github/workflows/ios-proof.yml`, which also walks through the app on an iPad, with large letters
and with the screen on its side, and keeps the build for a real iPhone, `ios-ipa.yml`, as an
unsigned `.ipa` for 14 days).

```
./gradlew -p ios :shared:compileKotlinIosSimulatorArm64   # any system
./gradlew -p ios :shared:bundleContent                    # texts, icons, documents and version
open ios/iosApp/Miga.xcodeproj                            # Mac
```

Coil is one version behind the Android app: a library built with a newer Kotlin than the project's
does not link on iPhone, so Kotlin has to be updated before the libraries.
