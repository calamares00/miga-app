# Miga for iPhone

The Android app's screens and data on iPhone. It opens in the simulator; it is not published
anywhere yet. It is a separate Gradle build, so the Android builds never touch it.

- `../shared/`: the code both apps share, which is nearly all of it. This build compiles it from the
  same files.
- `shared/`: what is written only for this app: where its texts and data are (`IosServices`,
  `AppLocale`) and the entry point from Swift (`MigaIosApp`).
- `iosApp/`: the Xcode project, and a UI test that walks through the app. The permission texts are in
  `Info.plist` (English) and `Miga/*.lproj/InfoPlist.strings`.

Not here yet: PDF and pictures of recipes, reading codes with the camera, dictation, the sound of a
video, automatic backups, widgets, work going on with the app in the background.

## Build

Kotlin compiles on any system; linking, the simulator and the tests need a Mac (see
`.github/workflows/ios-proof.yml`).

```
./gradlew -p ios :shared:compileKotlinIosSimulatorArm64   # any system
./gradlew -p ios :shared:bundleContent                    # texts, icons and documents
open ios/iosApp/Miga.xcodeproj                            # Mac
```

Coil is one version behind the Android app: a library built with a newer Kotlin than the project's
does not link on iPhone, so Kotlin has to be updated before the libraries.
