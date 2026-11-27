# Milestone 0: on-device spike

Date: 2026-11-20. Phone: Carlos's OPPO Find N5 `PKH110` (Snapdragon 8
Elite, 11 GB RAM, ColorOS 17, SDK 37). App and scripts: [`spike/`](../spike/).

## Verdict

**Go, on the GPU backend.** One recording becomes a filled form about
4 seconds after Paulo stops speaking, on the same hardware as his phone, with
no network. Sector, type, event and fix came out right on all 8 breakdown
test clips, the fault on 7 (one partial). The weak spots are the machine
field (6 of 8) and downtime (7 of 8), and Paulo confirms every form anyway.

One condition: the test clips are synthetic. Re-run the spike on Paulo's
real breakdown recordings when he sends them (the app stays installed;
`spike/README.md` has the steps). If accuracy drops sharply on his voice,
revisit before milestone 2. Milestone 1 (typed log and sync) does not
depend on the speech stack and can start now.

## What ran

| Part | Choice |
|---|---|
| Speech to text | Parakeet TDT 0.6B v3 int8 (sherpa-onnx 2.0.2, 4 CPU threads, greedy decoding), 670 MB on disk |
| Form filling | Gemma 4 E2B `gemma-4-E2B-it.litertlm` (LiteRT-LM 0.19.1), 2.59 GB on disk, greedy sampling, Portuguese system prompt, JSON parsed from the reply |
| Flow | Both models stay loaded. Each clip: transcribe, then a fresh conversation fills sector, machine, type, event, fault, fix, downtime |

Test set, 9 clips (16 kHz mono):

- `p01`: Paulo's real WhatsApp voice note (36 s). It answers questions about
  the app, not a breakdown, so it tests transcription on his voice and
  whether the model invents a breakdown.
- `t01` to `t08`: synthetic breakdown reports, 12 to 19 s, written in the
  factory's vocabulary (the 7 sectors, vagonas, extrusora, queimador,
  disjuntor) and spoken by Azure neural voices through edge-tts: 5 pt-PT,
  3 pt-BR (no pt-AO voice exists). Three have brown noise mixed in, one is
  rambling with fillers ("pronto, então, ah… sei lá"). Expected fields:
  [`spike/testdata/cases.json`](../spike/testdata/cases.json).

## Results

### Transcription

| Comparison | Word error rate | Words |
|---|---|---|
| Phone vs PC Parakeet reference (all 9 clips) | 4.8 % | 355 |
| Paulo's note, phone vs PC | 5.6 % | 89 |
| Phone vs the scripts (`t*` clips) | 8.1 % | 271 |
| PC vs the scripts (`t*` clips) | 5.2 % | 271 |

The PC reference runs Parakeet v3 as Q5_K_M GGUF, the phone as int8 ONNX,
so small differences are expected. Most phone-vs-PC differences are spelling
(`limpamos`/`limpámos`, `registar`/`registrar`, `wifi`/`wi-fi`). The real
misses on the phone: `afinou atenção` for "afinou a tensão", `desparou`,
`a varia mecânica`, `indireitamos`, `ventuinha`. None changed a filled
field except carrying "atenção" into one fix text.

Speed: about 14 times faster than real time. A 13 s clip transcribes in
0.9 s, an 18 s clip in 1.3 s, Paulo's 36 s note in 2.7 to 2.9 s.

### Field filling (GPU and CPU gave the same fields)

| Field | Correct, of 8 breakdown clips | Misses |
|---|---|---|
| Sector | 8 | |
| Type | 8 | |
| Event | 8 | |
| Fault | 7 + 1 partial | `t04` kept the tripped breaker, dropped the loose terminal |
| Fix | 8 | `t03` correctly empty (part still missing) |
| Machine | 6 | `t05` (carril) and `t06` (empurrador hidráulico) left empty |
| Downtime | 7 | `t03` "parado desde as dez" became 120 minutes |

52 of 56 fields fully correct, 1 partial. JSON parsed 9 of 9 times. For
Paulo's real note the model returned every field empty: it did not invent
a breakdown.

Text fields are near-verbatim sentences from the transcript ("O Mário
trocou a correia por uma nova e afinou atenção."), not summaries. That suits
a log Paulo confirms, but the prompt should ask for shorter phrasing.

Constrained JSON decoding (`ResponseFormat.json` with a schema) is not
usable in LiteRT-LM 0.19.1 with this model: in 4 of the 8 breakdown clips
it returned every field null except downtime. The spike's default is
prompt-only JSON.

### Time from stop to filled form (models already loaded)

Breakdown clips `t01` to `t08`, runs without memory sampling:

| Backend | Transcribe, median | Fill, median | Stop to form, median | Worst |
|---|---|---|---|---|
| GPU, run 1 | 1.0 s | 2.9 s | 3.9 s | 4.2 s |
| GPU, run 2 | 1.0 s | 3.2 s | 4.1 s | 4.5 s |
| CPU | 0.9 s | 8.3 s | 9.4 s | 10.2 s |

Paulo's 36 s note: 5.9 to 6.3 s on GPU, 9.0 s on CPU. Runs with the PC
polling `dumpsys meminfo` every second, on a warm phone, were 15 to 35 %
slower (GPU median 4.6 to 5.5 s, CPU 12.5 s).

GPU throughput: prefill about 1,000 tokens/s, decode about 40 tokens/s.
The prompt is about 310 tokens, a filled form 50 to 105.

Model loading, once per app start:

| Step | Time |
|---|---|
| Parakeet | 1.7 to 3.5 s |
| Gemma on GPU, first start after install | 13.7 s (builds its GPU cache) |
| Gemma on GPU, later starts | 4.3 to 7.1 s |
| Gemma on CPU | 0.8 to 1.3 s (memory-mapped) |

Starting the Gemma load when Paulo taps record hides it behind his speech.

### Memory

| Backend | Peak PSS (both models loaded) | Peak RSS | Drop in the phone's available memory |
|---|---|---|---|
| GPU | 1.85 to 1.9 GB (159 MB of it GPU) | 1.5 to 1.7 GB | 2.1 to 2.3 GB |
| CPU | 2.6 GB | 2.6 GB | 1.2 GB |

Parakeet alone holds about 0.8 GB. The plan's estimate of 3 to 4 GB was
high. With Carlos's usual apps open, the phone had 3.3 to 3.5 GB available
before a run, so the app fits but Android may close background apps while
it fills a form. No run was killed.

## Decisions for milestones 1 and 2

1. GPU backend for Gemma, CPU as the fallback when GPU init fails.
2. Prompt-only JSON, parsed in the app; no constrained decoding.
3. Load Gemma when recording starts, release both models after the form is
   filled, so the app does not hold 2 GB in the background.
4. Prompt changes to test on Paulo's real recordings: always fill the
   machine with the equipment named, downtime only when a duration is
   said, shorter field text.
5. Delivery: the two models total 3.3 GB. Gemma is one 2.59 GB file and
   Play allows 1.5 GB per asset pack, so it needs splitting across packs
   (and joining on the phone) or a one-time download from the API over
   Wi-Fi.
6. Not tested: Gemma 4 E2B also accepts audio directly, which could replace
   Parakeet. Parakeet already works well, so this stays a later option.

## Reproduce

See [`spike/README.md`](../spike/README.md). Raw results of each run were
kept in `D:/tmp/ceramica-spike/runs/` on drdoom, not in git; scores come
from `bun spike/scripts/score.ts`.
