# Milestone 2: voice

Date: 2026-11-20. Checked on Carlos's OPPO Find N5 (`PKH110`) with the
release build `0.2.0 (3)`, against the live API.

## What is built

- **One recording fills the form.** "Gravar ocorrência" records; while
  Paulo speaks the screen shows the text (Silero VAD cuts at pauses,
  Parakeet transcribes each piece) and ticks the "Diga" list (sector,
  machine, what broke, what was done, downtime). On stop, Parakeet reads
  the whole recording once and Gemma 4 E2B fills sector, machine, type,
  event, fault, fix, downtime, and the time and day when said. The review
  form tags those fields "Da gravação" until touched.
- **Recording the fix** of an open entry ("Gravar a solução") fills the
  fix and downtime and closes the entry.
- **Microphone in the event, fault and fix fields** for corrections:
  Parakeet on the phone; before the models are downloaded, Android's own
  recognizer.
- **The audio stays with the entry** (AAC, about 30 kbit/s, 95 KB for
  26 s), syncs like photos and plays in the detail with its text.
- **Models download inside the app** (3.3 GB, once): pinned files from
  Hugging Face and GitHub, SHA-256 checked, resumable, Wi-Fi only unless
  mobile data is ticked, with a progress notification. Not Play asset
  packs: Gemma is one 2.59 GB file and a pack holds 1.5 GB.
- **Everything runs offline.** Nothing in the voice path touches the
  network.

## Test recordings

10 clips through the real app on the phone (the test hook plays a WAV in
place of the microphone, in real time):

- `p02`: **Paulo's own breakdown report** (WhatsApp, 23 s, 2026-11-20):
  fieira, air leak in the clutch valve, teflon on the seals.
- `p01`: Paulo's earlier note about the app (not a breakdown).
- `t01` to `t08`: the synthetic breakdown reports from the spike.

## Results

| Measure | Result |
|---|---|
| Stop to filled form, median (10 clips) | **5.6 s** (max 6.9 s for the 36 s note) |
| of which: whole-recording transcription | 1.0 to 1.8 s (3.0 s for 36 s) |
| Recording the fix (8 s clip) | 2.8 s |
| Word error rate vs the PC reference | 6.0 % overall, Paulo's report 11.1 % |
| Sector | 9 of 9 |
| Type | 9 of 9 |
| Downtime | 9 of 9 after the app's checks (see below) |
| Machine filled | 9 of 9 |
| Peak app memory (PSS) while filling | 1.6 to 2.1 GB |
| Model download over Carlos's Wi-Fi | 3.3 GB in under 4 minutes, checksums included |
| APK size | 58 MB (speech and LLM runtimes; models not included) |

**Paulo's own recording** came out right: sector Fabricação, machine
"Fieira" (Parakeet heard "fiera"; Gemma corrected it), type Mecânica, fault
"Fuga de ar na válvula de acionamento da embreagem", fix "Desmontada a
válvula, aplicado teflone nos retentores. Problema resolvido.", no
downtime (none was said). Missed: that the fix is temporary, and the 2 mm.

Faults the review catches:

- `t02` "durante a noite" became "ontem": the date would be a day early.
- The fix recording "três horas e meia" became 180 minutes, not 210.
- Machine names vary between "ventilador grande" and "ventilador grande da
  estufa 2" on the same words.
- For Paulo's note about the app, Gemma still wrote an event ("Discussão
  sobre tipos de avaria e registo"); every other field stayed empty.

## Decisions taken during the milestone

1. **Final text from one pass over the whole recording**, not the live
   pieces. The live pieces lost context at pauses (WER 8.2 %, a lone
   "Android" came out as English); one pass is 5.4 % for the same clips and
   costs about 1 s at stop.
2. **Downtime is checked against the words.** Gemma once turned "parado
   desde as dez" into 2 minutes, and sometimes answers "3 horas" as text.
   The app converts units and drops a downtime when no minutes or hours were
   said.
3. **Gemma loads while recording and both models are freed back on the
   list**, so the app does not hold 2 GB in the background. Loading is
   hidden behind the speech.
4. The prompt asks for short fields, always a machine, and downtime only
   when a duration is said; the spike's misses (machine empty twice, an
   invented downtime) are gone on these clips.

## Found and fixed during the check

- R8 renamed sherpa-onnx's config fields, which its JNI reads by name: the
  release app aborted on the first recording. Keep rules added
  (`android/app/proguard-rules.pro`).

## Open

- Measured on one real recording of Paulo; more of his recordings will
  show the real error rate. Each one he sends can be added to
  `spike/testdata/cases.json` and replayed with the test hook.
- Weaker phones than the Find N5 are untested; Gemma falls back to the CPU
  (about 9 s per form in the spike) when the GPU is unavailable.
