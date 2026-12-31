# Miga for iPhone (proof)

Shows whether the Android app's code runs on iPhone. It opens in the simulator with the book list,
the recipes of a book and the recipe page, on the real database. It is not published anywhere, and
it is a separate Gradle build, so the Android builds never touch it.

- `../shared/`: the code both apps share, screens included. Everything ends up there; this build
  compiles it from the same files.
- `shared/`: what is written only for iPhone: the texts, the database and the frame around the
  screens that are not shared yet.
- `iosApp/`: the Xcode project, and a UI test that walks through the app.
- `fetch-packs.sh`: puts four of Miga's recipe packs in the app.

Not here: assistant, sync, shopping list, editing, search, settings, widgets, sharing.

## Build

Kotlin compiles on any system; linking, the simulator and the tests need a Mac (see
`.github/workflows/ios-proof.yml`).

```
./gradlew -p ios :shared:compileKotlinIosSimulatorArm64   # any system
./gradlew -p ios :shared:convertTexts && ios/fetch-packs.sh
open ios/iosApp/Miga.xcodeproj                            # Mac
```

Coil is one version behind the Android app: a library built with a newer Kotlin than the project's
does not link on iPhone, so Kotlin has to be updated before the libraries.
