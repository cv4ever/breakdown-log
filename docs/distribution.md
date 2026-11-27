# Distribution of the public app

Breakdown Log (`public` flavor, `me.carlosoliveira.logbook`) is open source
under GPL-3.0-or-later since 2026-11-27. It ships through three channels.

| Channel | APK signed by | Status |
|---|---|---|
| Google Play | Google (Play App Signing) | Closed test ([play-listing.md](play-listing.md)) |
| GitHub Releases | Carlos's upload key | From 1.0.0 |
| F-Droid | F-Droid's key (built from source) | [fdroiddata!59408](https://gitlab.com/fdroid/fdroiddata/-/merge_requests/59408), opened 2026-11-27 from `cv4ever/fdroiddata` (category Note, commit pinned, ivy repo removed in prebuild; the recipe below is the draft) |

Play and the others use different signatures, so a phone cannot update a
Play install with a GitHub or F-Droid APK, or the reverse.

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

The 1.0.0 arm64 APK is 59 MB.

## Not eligible: IzzyOnDroid and Codeberg

Checked 2026-11-27, no request sent:

- IzzyOnDroid's [AI policy](https://izzyondroid.org/docs/general/AppInclusionPolicy/)
  rejects apps whose code was written by generative AI tools, and apps
  that integrate LLMs. This app is both (Claude-written code, Gemma form
  filling). Its request form asks for that disclosure.
- Codeberg's Terms of Use § 2 (1) 7 forbid sharing projects that mostly
  consist of AI-written code, so neither the repository nor a request
  about it belongs on Codeberg.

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
