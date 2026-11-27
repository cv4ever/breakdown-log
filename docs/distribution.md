# Distribution of the public app

Breakdown Log (`public` flavor, `me.carlosoliveira.logbook`) is open source
under GPL-3.0-or-later since 2026-11-27. It ships through three channels.

| Channel | APK signed by | Status |
|---|---|---|
| Google Play | Google (Play App Signing) | Closed test ([play-listing.md](play-listing.md)) |
| GitHub Releases | Carlos's upload key | From 1.0.0 |
| F-Droid | F-Droid's key (built from source) | [fdroiddata!59408](https://gitlab.com/fdroid/fdroiddata/-/merge_requests/59408) from `cv4ever/fdroiddata`, CI green on 1.0.1, awaiting review |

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

The recipe is `metadata/me.carlosoliveira.logbook.yml` in fdroiddata
(branch `me.carlosoliveira.logbook` of `gitlab.com/cv4ever/fdroiddata`
until merged). Lessons from its first CI runs (2026-11-27):

- F-Droid's buildserver (Debian trixie) has only JDK 21, so the app must
  not pin a JDK toolchain; it sets Kotlin's `jvmTarget` to 17 instead (1.0.1).
- The recipe's prebuild deletes the GitHub `ivy` repository from
  `settings.gradle.kts`, since the AAR comes from the srclib build.
- `fdroid rewritemeta` must leave the file unchanged: LF line endings, and
  a long `cp` line split after `- cp ` (with the trailing space).
- Builds pin a commit hash. With `AutoUpdateMode: Version` and
  `UpdateCheckMode: Tags`, a new `v<versionName>` tag is picked up after
  merge, so a release only needs the tag.

`sherpa_onnx@v2.0.2` is commit `5d2bd37de78b223a2e8e00e25483d12c5b164299`,
the version in `android/gradle/libs.versions.toml`; keep the two in step.
