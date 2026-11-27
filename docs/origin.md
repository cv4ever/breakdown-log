# Origin: Livro de Ocorrências (Cerâmica A Preferível)

Breakdown Log began as a private app for one family factory, Cerâmica A
Preferível in Angola: a logbook of breakdowns and fixes, one tab per
factory section, recorded by voice and turned into a structured entry by
AI. That app is still built from this repository as the `family` flavor.
This page keeps the original request and feedback rounds.

Family app status: version 0.7.0 is on Play internal testing for
Paulo, Nuno and Carlos ([milestone-3.md](milestone-3.md)); voice
results in [milestone-2.md](milestone-2.md), typed log in
[milestone-1.md](milestone-1.md), spike in [spike.md](spike.md).
Releases: [release.md](release.md). The free public app is the `public`
flavor: [public-app.md](public-app.md).

Code: [`android/`](../android/) (app), [`server/`](../server/) (API,
[server.md](server.md)), sync protocol in [sync.md](sync.md).

## Request

From Paulo (factory), WhatsApp, 2026-11-20:

> Preciso de uma APP que faça as seguintes funções, basicamente um logbook de
> eventos na fábrica com separadores das diferentes secções onde eu registo
> (preferencialmente por voz depois transcrito e resumido por IA) as avarias
> e as soluções.
>
> Por exemplo: Secção produção, Data xxx, Evento xxxx, Avaria xxx, Solução xxxx

### Feedback 1 (2026-11-20)

Paulo liked the prototype and sent a hand-drawn structure:

- Sectors: Fabricação, Estufa, Carga de vagonas, Entrada forno, Forno,
  Saída forno, Descarga.
- Fault type: Mecânica or Eléctrica.
- Per entry: description of the fault, its fix, supporting images.
- Events organised chronologically.

All four are in the prototype (sector tabs, type field and filter, camera
and gallery photos, a timeline on each entry).

### Feedback 2 (2026-11-20, voice note)

- Other fault types exist, but keep only Mecânica and Eléctrica.
- Each sector has its machines, but keep it simple: no machine catalogue.
  The machine field offers the machines already recorded in that sector,
  plus free text.
- Only Paulo records.
- No Wi-Fi in the factory: record on the phone, sync to a cloud when there
  is internet.
- Everyone who has the app sees the same, updated log.
- Android.

The prototype now simulates offline use: the cloud icon toggles the
network, offline recordings wait on the phone as "Por preencher", and on
sync the AI fills them and asks Paulo to confirm.

### Feedback 3 (2026-11-20, via Carlos)

- At most 10 people see the records at first, but the app must support
  more.
- Everyone can edit. The prototype keeps each edit with its author in the
  entry's timeline ("Mário editou: Solução").

### Feedback 4 (2026-11-23, Paulo)

- At the end of a month, fold its events into one line with the month's
  name and an icon with the resolved count in green and the pending count
  in red. Built in 0.6.0: earlier months show as one row each; a tap opens
  the month by day. Search and the "Em aberto" filter show every month
  open.
- One more section, "Outros" (other or various sectors). Built in 0.6.0 as
  the last tab; app versions before 0.6.0 show its entries as "Sem sector".

### Built from Carlos's suggestions (2026-11-23, 0.7.0)

- Month report: an opened past month shows downtime per sector, the
  machines that broke more than once (tap one for its history) and
  "Exportar o mês". The export holds the entries the list shows for that
  month (sector tab and filters apply), and the share carries a one-line
  summary as its text, for apps that take a caption or email body.
- Machine history: "Todas as avarias de …" on an entry lists every fault of
  that machine with totals. A machine is its sector plus its name, ignoring
  case and accents.

## Prototype

`prototype/index.html`, a single static page with no build step, live at
<https://ceramica-ocorrencias.pages.dev/>. Voice, transcription and AI are
simulated, and nothing persists.

- Phone: the app fills the screen, Paulo's questions follow below it.
- Desktop: the app sits in a phone frame beside the questions.

Run locally: `python -m http.server 8765` in `prototype/`.
Deploy: `wrangler pages deploy prototype --project-name ceramica-ocorrencias`
(Cloudflare personal account).

What it shows:

- List of entries grouped by day, sector tabs with open-entry counts,
  filters (all, open, resolved, mechanical, electrical), search.
- Record: checklist that ticks as each item is heard, then transcribe,
  summarise and fill steps.
- Review: AI-filled form (sector, machine, fault type, event, fault, fix,
  photos, date, downtime, status, original recording) with progress and
  "from the recording" / "missing" tags, to correct before saving.
- Photos: camera or gallery; on a phone the camera button opens the camera.
- Detail: timeline (fault, machine running again, fix recorded).
- Open entries: record or type the fix later, which resolves the entry.
- Write instead of speaking, for noisy spots.

## Plan

No open questions for Paulo. The build plan, with backend choice, running
cost, milestones and risks, is in [plan.md](plan.md).
