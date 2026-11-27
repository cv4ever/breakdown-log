# Distribution of the public app

Breakdown Log (`public` flavor, `me.carlosoliveira.logbook`) is open source
under GPL-3.0-or-later since 2026-11-27. It ships through four channels.

| Channel | APK signed by | Status |
|---|---|---|
| Google Play | Google (Play App Signing) | Closed test ([play-listing.md](play-listing.md)) |
| GitHub Releases | Carlos's upload key | From 1.0.0 |
| IzzyOnDroid | Carlos's upload key (the GitHub APK) | Requested |
| F-Droid | F-Droid's key (built from source) | Merge request drafted below |

Play and the others use different signatures, so a phone cannot update a
Play install with a GitHub, IzzyOnDroid or F-Droid APK, or the reverse.
IzzyOnDroid and GitHub share the upload key and update each other.

## Rules that keep it eligible

- The `public` flavor carries no proprietary library: no Play Services,
  Play Core (the in-app update is `familyImplementation` only), Firebase or
  Sentry. Check with
  `./gradlew :app:dependencies --configuration publicReleaseRuntimeClasspath`.
- The only network use is the voice model download the person starts
  (Hugging Face, GitHub). F-Droid labels that **NonFreeNet**; it is not a
  rejection.
- Store text and graphics live in `fastlane/metadata/android/<locale>/`.
  Each release adds `changelogs/<versionCode>.txt` in both locales.

## GitHub release

1. Raise `versionCode`/`versionName` in the `public` flavor and add the
   changelog files.
2. Build: `./gradlew assemblePublicRelease bundlePublicRelease` (signing
   properties in docs/release.md, Public app).
3. Tag and upload. The asset's file name is what downloads see (a `#label`
   suffix only changes the label), so copy the APK under its public name:

```sh
cp android/app/build/outputs/apk/public/release/app-public-release.apk breakdown-log-<versionName>.apk
gh release create v<versionName> --title "Breakdown Log <versionName>" \
  --notes-file fastlane/metadata/android/en-US/changelogs/<versionCode>.txt \
  breakdown-log-<versionName>.apk
rm breakdown-log-<versionName>.apk
```

IzzyOnDroid picks the new APK up from the release by itself. The 1.0.0
arm64 APK is 59 MB.

## IzzyOnDroid

Requests go to <https://codeberg.org/IzzyOnDroid/repodata/issues> (a
Codeberg account is needed). Its rule of thumb is 30 MB per app; the
arm64 APK is larger because of the speech and LLM runtimes, so the request
asks for an exception. Request text:

```
Title: Breakdown Log (me.carlosoliveira.logbook)

Source: https://github.com/cv4ever/breakdown-log
License: GPL-3.0-or-later
APK: GitHub Releases, signed with the developer's release key
Metadata: fastlane/metadata/android (en-US, pt-PT)

An offline logbook for breakdowns and fixes, by sector and machine. No
account, no ads, no tracking. Optional on-device voice: after a one-time
download the person starts (3.3 GB, Parakeet v3 + Gemma 4 E2B from
Hugging Face), speech recognition and form filling run on the phone.

The APK is arm64-v8a only and above your 30 MB guideline because it
bundles sherpa-onnx/onnxruntime and LiteRT-LM native libraries; the models
themselves are not in the APK. Could you make an exception?
```

## F-Droid

F-Droid builds from source. Two native dependencies matter:

- **sherpa-onnx** comes from a GitHub release AAR, which F-Droid will not
  use. The build already takes `android/app/libs/sherpa-onnx.aar` instead
  when that file exists, so the recipe builds the AAR from source first,
  the way `com.antivocale.app` does in fdroiddata. As there, onnxruntime
  comes from the prebuilt `csukuangfj/onnxruntime-libs` release that
  sherpa-onnx's build script downloads.
- **LiteRT-LM** (`com.google.ai.edge.litertlm:litertlm-android`, Apache
  2.0) comes from Google Maven with prebuilt native code. F-Droid's
  scanner does not list it as non-free (2026-11-27), but a reviewer may
  still ask for a source build, which needs Bazel. That is the main risk.

Steps: open a merge request on <https://gitlab.com/fdroid/fdroiddata>
(a GitLab account is needed) adding `metadata/me.carlosoliveira.logbook.yml`,
then fix what its CI pipeline reports. Draft:

```yaml
Categories:
  - Office
License: GPL-3.0-or-later
AuthorName: Carlos Oliveira
WebSite: https://breakdown-log.pages.dev
SourceCode: https://github.com/cv4ever/breakdown-log
IssueTracker: https://github.com/cv4ever/breakdown-log/issues
Changelog: https://github.com/cv4ever/breakdown-log/releases

AutoName: Breakdown Log

RepoType: git
Repo: https://github.com/cv4ever/breakdown-log.git

AntiFeatures:
  NonFreeNet:
    en-US: Optional voice models are downloaded from Hugging Face.

Builds:
  - versionName: 1.0.0
    versionCode: 1
    commit: v1.0.0
    subdir: android/app
    sudo:
      - apt-get update
      - apt-get install -y wget build-essential cmake g++ zip unzip
    gradle:
      - public
    srclibs:
      - sherpa_onnx@v2.0.2
    prebuild:
      - mkdir -p libs
    build:
      - pushd $$sherpa_onnx$$
      - export SHERPA_ONNX_ENABLE_JNI=ON SHERPA_ONNX_ENABLE_C_API=OFF
      - ./build-android-arm64-v8a.sh
      - popd
      - J=$$sherpa_onnx$$/android/SherpaOnnxAar/sherpa_onnx/src/main/jniLibs
      - mkdir -p $J/arm64-v8a
      - cp $$sherpa_onnx$$/build-android-arm64-v8a/install/lib/lib*.so $J/arm64-v8a/
      - gradle -p $$sherpa_onnx$$/android/SherpaOnnxAar :sherpa_onnx:assembleRelease
      - cp $$sherpa_onnx$$/android/SherpaOnnxAar/sherpa_onnx/build/outputs/aar/sherpa_onnx-release.aar
        libs/sherpa-onnx.aar
    ndk: r27c

AutoUpdateMode: Version
UpdateCheckMode: Tags
CurrentVersion: 1.0.0
CurrentVersionCode: 1
```

`sherpa_onnx@v2.0.2` is commit `5d2bd37de78b223a2e8e00e25483d12c5b164299`,
the version in `android/gradle/libs.versions.toml`; keep the two in step.
