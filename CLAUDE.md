# Miga app

Android recipe and shopping list app (`org.calamares.miga`): Kotlin, Jetpack Compose, Room.

`shared/` is a Kotlin Multiplatform module with the code that also runs on iPhone; `app/` is the
Android app on top of it and `ios/` the iPhone one (for now a proof in the simulator, see its
README). Code moves from `app/` to `shared/` step by step, keeping its packages.

The iPhone work is gathered in the `iphone` branch: its pull requests go there, without raising the
version, and `iphone` goes to `main` when everything works, with one version and its release notes.
Bring `main` into it often.

## Conventions

- `shared/src/commonMain` has no Java or Android classes. The Android builds do not notice one, so
  check with `./gradlew -Pmiga.ios=true :shared:compileKotlinIosSimulatorArm64` (needs no Mac; CI
  does it on every branch). Its tests are in `commonTest`, with `kotlin.test`, no commas in names.
- Commits, pull requests, code comments and technical docs are written in **English**. App texts
  exist in Spanish and English (`res/values-es/strings.xml` and `res/values/strings.xml`), read
  through `L10n.str`.
- In the app, the AI features are called the "cooking assistant" (asistente de cocina), not "AI".
  Its guardrails keep it on cooking topics only.
- Every merge to `main` with a new `versionName` publishes a release: signed APKs, AAB and
  `SHA256SUMS.txt` on GitHub (as a prerelease), plus an upload to the Google Play open beta
  (track from the `PLAY_TRACK` repo variable, `beta`; anyone can join it). The public gets it later, the same AAB,
  with the "Publicar en producción" workflow, or right away when the PR has the `env/pro` label
  (see `docs/google-play.md`). So any change to the app in `main` needs:
  - `versionName` bumped and `versionCode` + 1 in `app/build.gradle.kts`;
  - release notes `<versionCode>.txt` in `app/src/main/assets/changelogs` (es),
    `app/src/main/assets/changelogs-en` and `fastlane/metadata/android/{es-ES,en-US}/changelogs`
    (max 500 characters each, in **every** language: Google Play rejects the whole upload
    otherwise, which kept 1.0.35 out of Play). `ReleaseNotesTest` checks it; run it before
    merging. Older notes stay.
- Two product flavors, identical except for update checks: `play` (the Play AAB, Play's in-app
  updates through `UpdateSource` in `src/play`) and `fdroid` (GitHub and F-Droid APKs, no Google
  libraries; `UpdateSource` in `src/fdroid` reads the latest stable GitHub Release). Anything
  flavor-specific goes in those source sets with the same API in both. Tests run on
  `testPlayDebugUnitTest`; CI also compiles and lints `fdroid`.
- In Claude Code cloud sessions Maven Central answers 429: to build there, install the Android SDK
  and point Gradle at a mirror with an init script outside the repository. CI has the last word and
  also builds the release AAB on every branch.
- `calamares00/miga-server` copies the built-in recipe categories, kitchen equipment and
  ingredient catalogue, and the recipe polish, health, nutrition and filing prompts.
  `ServerMirrorGoldenTest` keeps their output for `src/test/resources/server-mirror/input.json` in
  `server-mirror/<lang>.json`: when it fails after a deliberate change, regenerate with
  `MIGA_GOLDEN_WRITE=1 ./gradlew testPlayDebugUnitTest --tests '*ServerMirrorGoldenTest'`, commit,
  and bring the server in step (`tools/sync-app-mirror` there).
- Units go through `UnitInflection` (singular/plural). `calamares00/miga-server` keeps a copy for
  its PDFs: keep both in step.
- Publishing guides: `docs/google-play.md` and `docs/f-droid.md`.
