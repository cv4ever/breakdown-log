# Releases

This runbook covers the `family` flavor, Paulo's app: package
`ao.ceramica.ocorrencias`. The `public` flavor is the standalone Play app
([public-app.md](public-app.md)). Release builds are signed with the Play
upload key, kept outside the repository since it went public (2026-11-27):
`~/.android-keys/ocorrencias-upload.jks`, read from `FAMILY_UPLOAD_*`
(`STORE_FILE`, `STORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`) in
`~/.gradle/gradle.properties`. Backed up in Bitwarden (`agents` project):
`OCORRENCIAS_UPLOAD_KEYSTORE_B64` (base64, file SHA-256 in its note) and
`OCORRENCIAS_UPLOAD_KEYSTORE_PASSWORD`. A collaborator who signs releases
gets both from Carlos. If the key leaks, ask Play support to reset the
upload key (Play App Signing keeps the app's real signing key); phones with
the sideloaded APK would need a reinstall after that.

## Build

```sh
cd android
JAVA_HOME="C:/Program Files/Eclipse Adoptium/jdk-17.0.21.9-hotspot" ./gradlew.bat -p <absolute android dir> assembleFamilyRelease bundleFamilyRelease
```

Raise `versionCode` and `versionName` in the `family` flavor in
`app/build.gradle.kts` first. Outputs:
`app/build/outputs/apk/family/release/app-family-release.apk` (sideload)
and `app/build/outputs/bundle/familyRelease/app-family-release.aab` (Play).

## Sideloaded APK (now)

Send the APK by WhatsApp. On the phone: open it, allow WhatsApp to install
apps when asked, install. Updates are sent the same way and install over
the old version because the key is the same. The first open asks for the
invite code.

## Play internal testing

Set up 2026-11-20 on Carlos's developer account: app "Ocorrências"
(Portuguese (Portugal), free), internal testing list "Ocorrências: fábrica"
(Paulo, Nuno and Carlos). Testers join with the opt-in link from Play
Console on their phone, then install from Play. Internal testing skips Google's app
review; until a store listing is reviewed, Play shows the temporary name
"ao.ceramica.ocorrencias (unreviewed)".

A new release: raise `versionCode`/`versionName`, add its lines to
`RELEASES` in `src/family/.../ui/Releases.kt` (the "Novidades" card each phone shows once
after updating; skip only releases nobody would notice), build the AAB,
then Test and release → Internal testing → Create new release → upload →
release notes in `<pt-PT>` (the same lines) → Next → Save and publish.
Phones installed from Play show "Há uma versão nova · Atualizar" within a
few hours and update inside the app. Releases so far: `3 (0.2.0)`,
`4 (0.3.0)`, `5 (0.4.0)` (delete an entry; "Cancelar" instead of
"Descartar" when editing), `6 (0.4.1)` (undo a delete, admin list of deleted
entries, ask before discarding changes, visible list filters, app version in
the people list), `7 (0.5.0)` (Novidades card, in-app update banner, Exportar
to Excel/zip, recovery after a server restore), `8 (0.6.0)` (past months
folded into one row with resolved and open counts, sector "Outros"), `9
(0.7.0)` (month report and export, machine history).

**Order: server first, then the app.** Deploy and check the server
([server.md](server.md)) before publishing an app that depends on it. The
server stores unknown field names, so a new field no longer blocks sync,
but a new endpoint or a changed rule still needs the server live first;
phones update over days and must keep working against the server
throughout. Server changes stay backward compatible with every app version
still in the people list ("Pessoas e convites" shows each phone's version
and whether it came from Play). When an old version must stop syncing, raise
`MIN_APP_CODE` on the server after the new version is on Play
([server.md](server.md#minimum-app-version)).

For a store listing later, Play's app content forms:

| Declaration | Answer |
|---|---|
| Ads | No ads |
| App access | All functions need an invite code; give the reviewer a fresh one from `server/src/cli.ts` |
| Target audience | 18 and over |
| Content rating | Utility / productivity, no objectionable content |
| Data safety | Collects the person's name (from the invite), photos and text they enter. Sent encrypted, not shared, not sold. Users delete entries in the app; their history stays on the server, and the admin removes it on request |

Moving a phone from the sideloaded APK to Play needs one uninstall first:
Play re-signs the app with its own key. The server keeps every synced
entry, so after reinstalling and entering a new invite code the log comes
back; only edits not yet synced would be lost.

## Public app (Breakdown Log)

Package `me.carlosoliveira.logbook`, the `public` flavor
([public-app.md](public-app.md), listing in [play-listing.md](play-listing.md)).
Its upload key is not in the repo: `~/.android-keys/logbook-upload.jks`
(PKCS12, alias `upload`, certificate SHA-256 `00:17:9F:67:…:57:6E:D5`),
read from `LOGBOOK_UPLOAD_*` in `~/.gradle/gradle.properties`. Backed up in
Bitwarden (`agents` project): `LOGBOOK_UPLOAD_KEYSTORE_B64` (base64, file
SHA-256 in its note) and `LOGBOOK_UPLOAD_KEYSTORE_PASSWORD`. On another
computer, restore the file from the first and add the four properties.

```sh
cd android
JAVA_HOME="C:/Program Files/Eclipse Adoptium/jdk-17.0.21.9-hotspot" ./gradlew.bat bundlePublicRelease
```

Raise `versionCode`/`versionName` in the `public` flavor first. Output:
`app/build/outputs/bundle/publicRelease/app-public-release.aab`. Release
notes for the public app go in `src/public/.../ui/Releases.kt`.
