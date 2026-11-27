# Milestone 1: typed log, offline, shared

Date: 2026-11-20. Checked on Carlos's OPPO Find N5 (`PKH110`, ColorOS 17)
against the live API, with a second phone simulated from the PC
(`Mário (teste)`). The test data was wiped afterwards; the live log is empty.

## What is built

- **App** ([`android/`](../android/)): Kotlin, Jetpack Compose, Room,
  WorkManager. Screens as in the prototype: list with sector tabs and
  open-entry counts, filters (all, open, resolved, mechanical, electrical),
  search, open-faults banner, day groups with downtime totals; entry form
  (sector, machine from the sector's recent ones or free text, type, event,
  fault, fix, camera and gallery photos, date and time, downtime stepper and
  presets, status); detail with timeline and "edited by"; "Escrever a
  solução" for open entries; invite screen; admin screen to invite people
  and take access away. Voice comes in milestone 2, so the main button is
  "Nova ocorrência".
- **Sync** ([sync.md](sync.md)): every save is a batch of field edits.
  Different fields merge; on the same field the edit that reaches the server
  last wins and the older value stays in the timeline.
- **Server** ([server.md](server.md)): Bun API and its own PostgreSQL 17 on
  fxtt-vps, `https://ocorrencias-api.caprover.carlosoliveira.me`, invite
  codes for device tokens, rate limits, photos on a volume.

## Checks on the phone

| Check | Result |
|---|---|
| Invite code → access, wrong or used code refused | ✅ |
| New entry with camera photo, saved and synced | ✅ entry on the server, photo 187 KB after resizing to 1,600 px |
| Entry and photo from the other phone appear | ✅ after a sync, photo shown offline afterwards |
| Other phone writes the fix → entry resolved, timeline "Solução registada por Mário (teste)", "editado por" | ✅ |
| Offline: new entry and a fix saved, top bar "Sem rede · 6", detail "Por enviar" | ✅ |
| App update installed while edits were unsent | ✅ nothing lost |
| Same field edited on both phones while one was offline | ✅ the later sync won; both edits in the timeline |
| Back online → everything sent | ✅ about 7 s from turning airplane mode off, Wi-Fi rejoin included |
| Admin creates an invite, takes access from a phone; that phone gets 401 | ✅ |
| Own phone cannot be removed from the admin screen | ✅ shown as "Este telemóvel" |

Automated tests: 7 API tests (`server/test`, real PostgreSQL protocol via
PGlite) and 6 unit tests for merging and the timeline
(`android/app/src/test`).

## Measurements

| What | Value |
|---|---|
| Release APK (R8) | 2.3 MB |
| Cold start to first frame (`am start -W`) | 204 ms |
| App memory on the list (PSS) | 78 MB |
| One push from Portugal to the API | 121 ms |
| Server memory at idle | API 6 MB of 256 MB, database 53 MB of 512 MB |

## Found and fixed during the check

- With a VPN app (Tailscale) on, Android reported the phone online in
  airplane mode, and sync waited out a retry delay of about 65 s after the
  network came back. The app now ignores VPNs when deciding it is online and
  starts a sync the moment a real network returns.
- Status bar icons were white on the cream background.

## Open

- **Paulo's phone:** Carlos chose both routes (2026-11-20): the APK
  `0.1.1 (2)`, signed with the Play upload key, goes to Paulo by WhatsApp
  now with an admin invite code, and Play internal testing follows
  ([release.md](release.md)). Not confirmed installed on his phone yet.
- Backups of the new database and photos are milestone 3 work
  ([server.md](server.md)); until then the data exists only on fxtt-vps and
  the phones.
- A deploy restarts the API with about 15 s of 502s; phones retry, so
  nothing is lost.
