# Build plan (v2)

Status: approved by Carlos on 2026-11-20, including the one-recording flow
with on-device form filling and a public HTTPS hostname for the API.
Replaces the Firebase plan after Carlos's constraints below.

## Constraints

- Private family app, not commercial.
- No new running costs. Use what Carlos already runs: fxtt-vps (CapRover,
  PostgreSQL, nightly backups to R2), Thanos, the Play developer account.
- Works offline end to end, transcription included, so speech recognition
  runs on the phone.
- No external model if possible. If one is needed, Paulo's ChatGPT
  subscription, not a paid API.

## Requirements

- Paulo records. Up to 10 people at first, more later, and everyone reads
  and edits every entry. All on Android.
- No network on the factory floor: everything works offline and syncs when
  the phone gets internet.
- Entry: sector (7 fixed), machine (free text, recent ones offered), type
  (Mecânica or Eléctrica), event, fault, fix, photos, date and time,
  downtime, status. A timeline with every edit and its author.

## Architecture

```mermaid
flowchart LR
  subgraph Phone[Each phone, offline]
    A[Compose app] --> R[(Room)]
    A --> M[Parakeet v3 on device<br/>sherpa-onnx]
  end
  R -- WorkManager push and pull<br/>when online --> API[Logbook API<br/>CapRover on fxtt-vps]
  API --> PG[(Own PostgreSQL<br/>CapRover app)]
  API --> V[(Photo and audio volume)]
  PG -. nightly backup .-> R2[(R2, existing job)]
```

- **App:** Kotlin, Jetpack Compose, Material 3, website colours, minSdk 26.
- **Phone storage:** Room is the source of truth on the phone. Every entry
  and every edit has a UUID and a timestamp, so the app works fully offline.
- **Sync:** WorkManager pushes local changes and pulls others' changes since
  the last cursor whenever a network appears. Edits are stored per field
  with author and time. Different fields merge; on the same field the later
  edit wins and the older value stays in the history.
- **Server:** a small API (Bun and TypeScript, the stack of Carlos's other
  services) and a dedicated PostgreSQL, both CapRover apps on fxtt-vps,
  separate from the FxTT databases. Photos and audio go to a persistent
  volume. The database joins the existing nightly R2 backup and monthly
  restore check. fxtt-vps has 11 GB RAM and 86 GB disk free (checked
  2026-11-20).
- **Accounts:** no Google or Firebase sign-in. An admin (Paulo or Carlos)
  creates a one-time invite code per person. The app exchanges it for a
  device token, and the API rejects anything without a valid token. Admins
  can revoke a device.
- **Distribution:** Play internal testing on Carlos's existing developer
  account: free, invite-only, automatic updates. The speech models (3.3 GB)
  download once inside the app, over Wi-Fi by default, straight from their
  public sources (Hugging Face and GitHub, pinned revisions, SHA-256
  checked), so the APK stays small and fxtt-vps serves no model traffic.
  Play asset packs were dropped: Gemma is one 2.59 GB file and a pack holds
  1.5 GB (decided in milestone 2).

## Speech and "AI" without external models

| Job | How | Network |
|---|---|---|
| Speech to text | Parakeet TDT 0.6B v3 (int8, about 650 MB) through sherpa-onnx, with Silero VAD for a live transcript while recording | None |
| Fallback speech to text | Android's on-device recognizer with the Portuguese offline pack, for weaker phones | None |
| Fields from one recording | Gemma 4 E2B (about 2.6 GB) through Google's LiteRT-LM, reading the transcript and returning sector, machine, type, event, fault, fix and downtime as JSON | None |
| Corrections and weaker phones | Taps for sector, type, downtime and date; a mic button on the fault and fix fields | None |

Evidence: Paulo's WhatsApp voice note transcribed cleanly with Parakeet v3
on Carlos's PC (local, no API). The open-source app
[android-local-transcribe](https://github.com/mtib/android-local-transcribe)
runs the same model fully on device on Android.

Paulo's phone is an OPPO Find N5 (Snapdragon 8 Elite, 12 or 16 GB RAM),
the same model as Carlos's. That is flagship hardware, the class Google's
LiteRT-LM benchmarks target, so the prototype's flow can stay: one free
recording, then the on-device model fills the form for Paulo to confirm.
Other members' phones may be weaker; they mostly read and edit, and get the
per-field mic buttons and taps instead of the model.

### Paulo's ChatGPT subscription

A ChatGPT subscription has no API, and a third-party app cannot use it. It
also needs internet, which the factory lacks. It is not needed with the
design above. A later, optional use: an MCP connector on the API so Paulo
can ask ChatGPT questions about the log ("quantas avarias no forno este
mês?"). Custom MCP connectors depend on his ChatGPT plan; check before
promising it.

## Running cost

Nothing new: fxtt-vps, R2 (well inside the existing free tier), the Play
account and Thanos are already paid for. No per-use API.

## Milestones

Each milestone ends with an APK on Paulo's phone.

0. **On-device spike on Carlos's Find N5** (same hardware as Paulo's). A
   throwaway app runs Parakeet v3 and Gemma 4 E2B on 5 to 10 of Paulo's
   real recordings. It measures transcription accuracy, field accuracy and
   seconds from stop to filled form before anything else is built.
   Done 2026-11-20 on synthetic clips, go: [spike.md](spike.md).
1. **Typed log, offline, shared.** Invites, sectors, list with filters and
   search, entry form, photos, detail with timeline and edit history, sync
   through the API.
   Built 2026-11-20, checked on Carlos's phone: [milestone-1.md](milestone-1.md).
2. **Voice.** One recording, on-device transcription and field filling,
   live transcript while recording, the review step, the audio kept with
   the entry, per-field mic buttons for corrections.
   Built 2026-11-20, checked on Carlos's phone: [milestone-2.md](milestone-2.md).
3. **Rollout.** Members invited, backups and restore check covering the new
   database, crash reporting (the existing Sentry org).
   Done 2026-11-20: [milestone-3.md](milestone-3.md).

## Risks

- **Speed and memory on the phone.** Parakeet (about 650 MB) and Gemma 4
  E2B (about 2.6 GB) together are an estimate of 3 to 4 GB of memory while
  filling a form, within a 12 GB phone but unmeasured. Milestone 0 measures
  it. If filling is too slow, the app keeps the transcript and fills the
  form in the background.
- **Field accuracy of a small model in Portuguese.** Unmeasured; milestone
  0 tests it on Paulo's own recordings. Paulo confirms every filled form, so
  a wrong field costs a tap, not a wrong record.
- **Public endpoint.** Phones in Angola reach the API over the internet, so
  it needs a public HTTPS hostname on CapRover, unlike Carlos's tailnet-only
  services. Token auth and rate limits protect it.
- **Shared VPS.** The logbook runs next to FxTT production. Its own
  PostgreSQL, with memory limits on both apps, keeps a fault in one away
  from the other.
- **Two people editing the same field offline.** The later sync wins, and
  the history keeps the earlier value.
