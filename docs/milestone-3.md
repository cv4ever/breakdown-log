# Milestone 3: rollout

Date: 2026-11-20. Carlos approved using his browser for the Play Console
and Sentry steps.

## Distribution

- Play app **"Ocorrências"** (`ao.ceramica.ocorrencias`) created on
  Carlos's developer account: Portuguese (Portugal), free, Play's automatic
  protection on.
- Internal testing track with the email list "Ocorrências: fábrica":
  Paulo, Nuno and Carlos.
- Releases `3 (0.2.0)` (voice) and `4 (0.3.0)` (crash reports) published to
  the track; internal testing has no Google review.
- Until the store listing is complete and reviewed, testers see the
  temporary name "ao.ceramica.ocorrencias (unreviewed)" in Play. The app
  itself shows "Ocorrências".
- Sideloaded APKs are signed with the same upload key, so updates install
  over them; moving to the Play version needs one uninstall
  ([release.md](release.md)).

## Members

Admin invite codes for Paulo and Nuno (valid to 2026-11-27). Both can invite
the rest of the team from the app. Carlos has his own admin code.

## Backups and restore check

The logbook's database (`ocorrencias`) and its photo and recording volume
(`ocorrencias-files`) joined fxtt-vps's nightly encrypted R2 backup and
the monthly restore check on Thanos ([server.md](server.md)). First run
2026-11-20: both archives uploaded; the restore check restored the
database into a disposable PostgreSQL 17 with the same 5 tables as
production and found every listed file in the archive.

## Crash reports

Sentry project `ocorrencias-android` in the `forextradingtools` org (EU),
added in `0.3.0`. Checked: the phone's app starts reached Sentry as 3
sessions within a minute. No personal data, screenshots or tracing.

## Open

- Store listing (description, icon, screenshots) and Play's app content
  forms, if the temporary name in Play should go. Not needed for internal
  testing.
- Debug symbols for native crashes are not uploaded (Play and Sentry both
  warn); Kotlin crashes read fine without them.
