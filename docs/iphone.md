# Miga on iPhone and iPad

The iPhone app is the Android app's own code (`shared/`) with a thin layer for iOS (`ios/`, see its
[README](../ios/README.md) for the code). It runs on iOS 16 or later, on iPhone and iPad.

## Where it stands

It is **not in the App Store or TestFlight**: both need Apple's paid developer account, which the
project does not have. What exists is an **unsigned `.ipa`**, attached to each GitHub Release as
`Miga-<version>-unsigned.ipa`. It has been tried in the simulator only, never on a real iPhone.

## Installing the unsigned .ipa

An iPhone only runs signed apps, so the file has to be signed with an Apple account of one's own.
With a free account:

1. On a computer (Mac or Windows), install a tool that signs and installs `.ipa` files, such as
   [AltStore](https://altstore.io) or [Sideloadly](https://sideloadly.io).
2. Download `Miga-<version>-unsigned.ipa` from the
   [latest release](https://github.com/calamares00/miga-app/releases) and check it with
   `SHA256SUMS.txt`.
3. Connect the iPhone, open the `.ipa` with the tool and sign in with the Apple account.
4. On the iPhone, trust that account in Settings › General › VPN & Device Management, and turn on
   Developer Mode (Settings › Privacy & Security) if the system asks for it.

The limits are Apple's: with a free account the signature lasts **7 days** (the tool has to sign it
again, the data stays), and there can be three such apps on a device. With the paid account it lasts
a year.

## What works and what does not

The whole app: recipes, books, packs, shopping list, cooking mode with timers, the cooking
assistant, sync with a server, backups, PDF and picture of a recipe, reading codes, dictation.

| | On iPhone |
|---|---|
| Automatic backup and sync with the app closed | When iOS gives the app a turn, which depends on how much it is used; no set time. The backup is also made as the app opens when one is owed |
| Notices | Only the cooking timers. A failed backup shows in the settings |
| App language | Chosen in the phone's settings, not in the app |
| Updates and rating | No notice: there is no store |
| Crash reports | The system's, not the app's |
| `http://` servers | Only on the local network |
| Widget, "Share to Miga" from other apps | Not yet |

Never tried on a real device: the camera (codes), the microphone (dictation), background work,
iCloud Drive as the backup folder, and importing the recipe told in a real post's video.

## How it is built and checked

- `ios-proof.yml` runs on every branch that touches `shared/`, `ios/` or the Gradle files, on
  GitHub's Macs, in parallel with the Android workflow: the tests of the shared code in the
  simulator and a walk through the app with screenshots and a video (iPhone, then an iPad, with
  large letters and the screen on its side). The build for a real iPhone (`ios-ipa.yml`), kept as
  an artifact for 14 days, runs when a pull request into `main` is opened and when the workflow is
  run by hand.
- `ios-cache.yml` keeps on `main` the Kotlin/Native compiler and what it builds once per library,
  which the two jobs above read: with it their links take about half the time.
- When a version is published (`android-build.yml`), the same build runs next to Android's and the
  `.ipa` is added to the GitHub Release once it exists. Android never waits for it: if the iPhone
  build fails, the release is there without the `.ipa`.
- The version is the Android app's (`app/build.gradle.kts`).

## Publishing in a store

It needs the Apple Developer Program (99 USD a year). With it: signing in CI, TestFlight for testers
and then the App Store (or an alternative marketplace in the EU). Before that: the App Store
listing, the privacy answers (the app collects nothing; see `PrivacyInfo.xcprivacy`), and a look at
Apple's rules on importing recipes from other apps' posts.
