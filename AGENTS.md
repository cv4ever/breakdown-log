# Livro de Ocorrências

Two Android apps from one codebase: the `family` flavor, a private app for
Paulo, a family member, to log breakdowns and fixes at the Cerâmica A
Preferível factory, and the `public` flavor, Breakdown Log, a free app for
anyone. Not commercial. Read [docs/origin.md](docs/origin.md) for Paulo's
request and the feedback rounds, [docs/public-app.md](docs/public-app.md)
for the public app, and [docs/plan.md](docs/plan.md) for the architecture.
The prototype in `prototype/` is the agreed UX: match it.

## Public repository

Open source under GPL-3.0-or-later since 2026-11-27, published as
`cv4ever/breakdown-log`; the private history before that is archived in
`cv4ever/ceramicapreferivel-logbook`. Never commit signing keys,
passwords, email addresses, phone serials or anyone's recordings.
The `public` flavor must stay free of proprietary libraries (no Play
Services, Play Core, Firebase or Sentry): F-Droid builds it
(docs/distribution.md). IzzyOnDroid and Codeberg refuse AI-written code;
don't submit there.

## Fixed constraints (Carlos, 2026-11-20)

- No new running costs: reuse fxtt-vps (CapRover, its own PostgreSQL, the
  existing nightly R2 backup), Thanos and the existing Play developer
  account.
- Everything works offline on the phone, speech to text and form filling
  included. Models run on device; no paid API. Paulo's ChatGPT subscription
  is not usable by the app.
- Approved: one free recording filled by an on-device model (Parakeet v3 +
  Gemma 4 E2B), per-field mic buttons and taps for corrections; a public
  HTTPS hostname on fxtt-vps for the API, protected by invite-code device
  tokens and rate limits.

## Devices

- Paulo: OPPO Find N5, global model, in Angola, no Wi-Fi at the factory.
- Carlos's test phone, same hardware: OPPO Find N5 `PKH110` (Chinese
  ColorOS 17, SDK 37, 11 GB RAM, Google Play services present, about 15 GB
  free on /data), connected by USB to drdoom.
- adb is not on PATH: `$LOCALAPPDATA/Android/Sdk/platform-tools/adb.exe`.
- Gradle or `JAVA_HOME` errors on this Windows machine: read the
  `android-project-bootstrap-windows` skill first.

## Speech test data

- Paulo's recordings arrive as WhatsApp voice notes in
  `C:\Users\Carlos\Downloads\Media\` (`WhatsApp Ptt *.ogg`). The first one
  answers questions about the app, not a breakdown; real breakdown samples
  are still to come from him.
- Reference transcripts on the PC, same Parakeet v3 model: from the
  omp-config checkout run `bun` with
  `new LocalTranscriber().transcribe(readFileSync(file), [])` from
  `scripts/telegram-speech.ts`. Compare the phone's output against it.

## Prototype

Static page, no build. Deploy after any change:
`bunx wrangler@4 pages deploy prototype --project-name ceramica-ocorrencias --branch main`
with `CLOUDFLARE_API_TOKEN={{bws:<WORKBENCH_CLOUDFLARE_PAGES_TOKEN>}}` and
`CLOUDFLARE_ACCOUNT_ID=a1f804d4855fa8c081645b27965f8500`; then delete the
`.wrangler/` folder it leaves. Live at https://ceramica-ocorrencias.pages.dev/.

## Working agreement

- UI text lives in `android/app/src/main/res/values/strings.xml` (English,
  the default) and `values-pt/strings.xml` (Portuguese as spoken in Angola
  and Portugal); every key goes in both. Paulo's `family` build is always
  Portuguese. Composables use `stringResource`, other code `L10n`. Code,
  docs and commits are English.
- Each milestone ends with an APK installed and checked on Carlos's phone,
  and its measured results written into `docs/`.
- Server changes on fxtt-vps follow the engineer's fxtt-vps maintenance
  policy (knowledge/operations.md in the omp-config agent definition).
