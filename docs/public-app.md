# Public app plan

Status: approved by Carlos on 2026-11-25. Milestone P1 built.

A free Play app for anyone who keeps a log of breakdowns and fixes, built
from the same code as Paulo's factory app. It is standalone: the log lives
on the phone, and the app talks to no server of Carlos's.

## Decisions

- **One repository, two Gradle flavors**, not a fork. Fixes reach both apps.
    - `family`: Paulo's app as it is today. Package `ao.ceramica.ocorrencias`,
      invites, sync with the API on fxtt-vps, Sentry.
    - `public`: the Play app. Package `me.carlosoliveira.logbook`, no sync
      code, no Sentry, no invite. The package is fixed at the first Play
      upload; until then it can still change.
- **Languages:** English (default for every phone language) and
  Portuguese (`pt-*` phones). The family build is always Portuguese.
- **Network use in `public`:** the one-time voice model download from its
  public sources (Hugging Face, GitHub). Nothing else. No Play library
  either (2026-11-27): Play updates the app by itself, and F-Droid and
  IzzyOnDroid need a build without proprietary code
  ([distribution.md](distribution.md)).
- **Open source:** GPL-3.0-or-later, public repository
  `cv4ever/breakdown-log` (Carlos, 2026-11-27).
- **Who edits:** the public app asks the person's name once on first open.
  It signs each edit in the entry's history, as invite names do in `family`.
- **Icon:** a checklist page, two entries ticked and one open (Carlos,
  2026-11-25), replacing the factory's CP logo. Source
  `android/app/src/public/logo.svg`; the mipmap PNGs and the 512 px Play
  icon (`ic_launcher-playstore.png`) are rendered from it with ImageMagick.

## How the flavors differ

The seam is `Edition` (`android/app/src/main/.../Edition.kt`). Each flavor
source set provides `createEdition(app, graph)` and its release notes
(`ui/Releases.kt`).

| | `family` | `public` |
|---|---|---|
| Start screen | Invite code | Name, once |
| `Edition.sync` | Server sync, people screen, update-required banner | `null` |
| Deleted entries list | Admins | Always |
| Crash reports | Sentry | Play Console vitals |
| Release notes card | `family/.../ui/Releases.kt` | `public/.../ui/Releases.kt` |
| Code | `src/family/` (`sync/`, `AccessScreens.kt`, `FamilyEdition.kt`) | `src/public/` (`PublicEdition.kt`) |

Everything else (Room log, form, voice, export, month report) is shared in
`src/main/`. The sync columns in the Room schema stay shared, unused by
`public`, so both apps keep one database schema.

## Milestones

Each one ends with both APKs installed on Carlos's phone and the family
app still syncing.

1. **P1 Flavors.** `Edition` seam, sync and Sentry only in `family`,
   name screen in `public`, both apps installable side by side. Built
   2026-11-25, checked on Carlos's phone.
2. **P2 Generic log.** Built 2026-11-25. Sectors and fault types are a
   `Catalog` (`data/Catalog.kt`): the public app picks a template after
   the name (`data/Templates.kt`: factory, building, vehicle fleet,
   restaurant) and edits it in Menu › Sectores e tipos.
   It is kept as JSON in app preferences, not Room, so it needs no schema
   migration. Entries store only ids: a rename shows on old entries, and a
   removed sector or type is kept as retired so old entries keep its name.
   A log may have no fault types; the form then skips the question. The
   voice prompt (`FormFill.kt`) and the checklist (`Checklist.kt`) are
   built from the lists and the template's place and machine examples.
   `family` uses Paulo's lists, fixed and not editable, with the same ids;
   editing them there would need the lists to sync through the server.
3. **P3 Languages.** Built 2026-11-25. All UI text is in `res/values`
   (English) and `res/values-pt` (Portuguese); composables use
   `stringResource`, view models and formatters `L10n` (`L10n.kt`). The
   family flavor forces Portuguese through `BuildConfig.FORCED_LANGUAGE`.
   The public app declares both in `locales_config.xml`, so Android 13+
   offers a per-app language in Settings. Templates exist in both
   languages with the same ids, and the voice prompt, the spoken checklist
   cues and the reply parsing ("today"/"hoje") follow the app language.
   The timeline is stored as structured events and worded on screen, and
   the export takes its column names from the strings. Family-only screens
   (invites, people, release notes) stay Portuguese literals.
4. **P4 No data loss.** Built 2026-11-25. Two layers, public build only
   (the family log is on the server):
    - Android's own backup (`res/xml/data_extraction_rules.xml`,
      `backup_rules.xml`): the database and the name, lists and backup
      date go to the Google account backup (25 MB limit, so no photos);
      a phone-to-phone transfer also takes photos and recordings. Voice
      models and WorkManager's database never go.
    - Menu › Backup: a ZIP the person saves anywhere (`data/Backup.kt`):
      every edit, so the full history returns, plus name, lists, photos
      and recordings. Restore merges by edit id, so restoring twice adds
      nothing, and lists merge by id (`Catalog.mergedWith`). First open
      also offers Restore, so a new phone starts from the old log. The
      CSV export was not reused: it has no history to restore.
5. **P5 Voice optional.** Built 2026-11-25, both builds. Without the voice
   models on the phone, the main button reads "New breakdown" and opens
   the typed form, and an open entry offers "Write the fix"; with them,
   the button records as before (Paulo's phone is unchanged). Menu ›
   Voice on the phone is offered only on phones with at least 6 GB of RAM
   (`ModelStore.supported`, total memory of 5.5 GB or more: filling a form
   holds 1.6 to 2.6 GB, docs/spike.md). The 3.3 GB download shows its
   size and the free space first, refuses to start without room for it
   plus 500 MB, and waits for Wi-Fi unless mobile data is ticked. The
   per-field microphones keep using Android's own recognizer until then.
6. **P6 Play release.** In progress 2026-11-25. Done: Menu › About (version,
   privacy policy link, credits for Parakeet CC BY 4.0, Gemma 4 and the
   libraries), the public app's own upload key outside the repo, a signed
   release AAB (1.0.0, code 1), the privacy policy and landing page at
   <https://breakdown-log.pages.dev> (source `site/`), listing text and
   graphics ([play-listing.md](play-listing.md)). Left: phone screenshots,
   Carlos's approval of the listing, and the Play Console steps in
   play-listing.md, which need his Edge session.

## Risks

- **Closed test before production.** The account is a new personal
  account (Dreamfeather needed the 12-tester, 14-day closed test in
  November 2026), so this app needs one too [INFERENCE: Google applies it
  per app]. Free apps are not exempt.
- **Model licences.** Checked 2026-11-25: Gemma 4 is Apache 2.0; Parakeet
  v3 is CC BY 4.0, credited in Menu › About.
- **Support load.** Public users email the developer address on the
  listing. Keep the app simple enough that this stays rare.
