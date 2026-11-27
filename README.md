# Breakdown Log

An offline Android logbook for breakdowns and fixes, by sector and machine.
Speak, and the form fills itself, on the phone, without a network.

- One tab per sector, with your own sectors and fault types (templates for a
  factory, a building, a vehicle fleet or a restaurant).
- Each entry: machine, fault type, what happened, the fix, photos, when it
  happened and how long work stopped. Open breakdowns stay on top.
- Month reports (downtime by sector, machines that broke more than once),
  machine history, export to a spreadsheet.
- Optional voice: on phones with 6 GB of memory or more, a one-time 3.3 GB
  download puts speech recognition ([Parakeet TDT 0.6B v3][parakeet] via
  [sherpa-onnx]) and form filling ([Gemma 4 E2B][gemma] via [LiteRT-LM])
  on the phone. Nothing you say leaves it.
- No account, no ads, no tracking. Backups are a file you save where you
  like. English and Portuguese.

<img src="fastlane/metadata/android/en-US/images/phoneScreenshots/1.png" width="200" alt="Entry list"> <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/3.png" width="200" alt="Entry detail"> <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/2.png" width="200" alt="Month report">

## Download

- APK: [GitHub Releases](https://github.com/cv4ever/breakdown-log/releases)
- IzzyOnDroid and F-Droid: requested, see
  [docs/distribution.md](docs/distribution.md).

Android 8 or newer, 64-bit ARM phones.

## Build

JDK 17 and the Android SDK.

```sh
cd android
./gradlew assemblePublicDebug       # app/build/outputs/apk/public/debug/
./gradlew testPublicDebugUnitTest
```

A release build (`assemblePublicRelease`) is unsigned unless the
`LOGBOOK_UPLOAD_*` signing properties are set in
`~/.gradle/gradle.properties`.

## Repository

- `android/`: the app. Two Gradle flavors share the code in `src/main/`:
    - `public`: Breakdown Log, standalone, package `me.carlosoliveira.logbook`
      ([docs/public-app.md](docs/public-app.md)).
    - `family`: the private app it grew from, which shares one factory's
      log through a small server ([docs/origin.md](docs/origin.md)).
- `server/`: the family app's sync API (Bun, PostgreSQL),
  [docs/sync.md](docs/sync.md).
- `site/`: the landing page and privacy policy,
  <https://breakdown-log.pages.dev>.
- `prototype/`, `spike/`: the clickable prototype and the on-device speech
  spike that came first.

## License

[GPL-3.0-or-later](LICENSE). The voice models are downloaded from their
publishers and keep their own licences: Parakeet v3 CC BY 4.0, Gemma 4
Apache 2.0, Silero VAD MIT.

[parakeet]: https://huggingface.co/nvidia/parakeet-tdt-0.6b-v3
[sherpa-onnx]: https://github.com/k2-fsa/sherpa-onnx
[gemma]: https://ai.google.dev/gemma
[LiteRT-LM]: https://github.com/google-ai-edge/LiteRT-LM
