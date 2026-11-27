# Milestone 0 spike (throwaway)

Measures Parakeet TDT 0.6B v3 int8 (sherpa-onnx 2.0.2) and Gemma 4 E2B
(LiteRT-LM 0.19.1) on the OPPO Find N5. Results: [docs/spike.md](../docs/spike.md).

The app has no UI beyond a log. It transcribes every WAV in its
`files/audio` folder, fills the logbook fields from each transcript, and
writes `files/results-<backend>.json` with timings and memory.

## Files not in git

- `app/libs/sherpa-onnx-2.0.2.aar`:
  `https://github.com/k2-fsa/sherpa-onnx/releases/download/v2.0.2/sherpa-onnx-2.0.2.aar`
- Parakeet: `sherpa-onnx-nemo-parakeet-tdt-0.6b-v3-int8.tar.bz2` from the
  sherpa-onnx `asr-models` release.
- Gemma: `gemma-4-E2B-it.litertlm` from
  `huggingface.co/litert-community/gemma-4-E2B-it-litert-lm`.
- Paulo's recordings (private).

## Build and install

```sh
JAVA_HOME="C:/Program Files/Eclipse Adoptium/jdk-17.0.21.9-hotspot" \
  ./gradlew.bat -p <absolute spike dir> assembleRelease
```

The first install on Carlos's phone has to be tapped from a file manager:
InstallerX Revived blocks ADB installs of new packages. Updates install
with `adb install -r app/build/outputs/apk/release/app-release.apk`.

Push the data (Windows paths for local files; adb does not read `/d/...`):

```sh
ADB="$LOCALAPPDATA/Android/Sdk/platform-tools/adb.exe"
D=/sdcard/Android/data/ao.ceramica.spike/files
"$ADB" shell mkdir -p $D/models/parakeet $D/audio
"$ADB" push <parakeet dir>/encoder.int8.onnx <parakeet dir>/decoder.int8.onnx \
  <parakeet dir>/joiner.int8.onnx <parakeet dir>/tokens.txt $D/models/parakeet/
"$ADB" push gemma-4-E2B-it.litertlm $D/models/
"$ADB" push <16 kHz mono WAVs> $D/audio/
"$ADB" shell chmod 777 $D/models $D/models/parakeet $D/audio
```

Folders created by `adb shell` are not readable by the app until the
`chmod`.

## Add a recording

```sh
ffmpeg -i "WhatsApp Ptt ….ogg" -ar 16000 -ac 1 -c:a pcm_s16le p02.wav
```

Push it to `$D/audio/`, add its PC reference transcript to
`testdata/pc-reference.json` (the omp-config `LocalTranscriber`, see
AGENTS.md), and its expected fields to `testdata/cases.json`.

## Run and score

```sh
bash scripts/run.sh gpu false gpu-run    # backend cpu|gpu, constrained JSON true|false
bun scripts/score.ts D:/tmp/ceramica-spike/runs/gpu-run.json testdata/pc-reference.json testdata/cases.json
```

`run.sh` samples `dumpsys meminfo` every second, which slows the run by
15 to 35 %. For timings, start the app directly and pull the results:

```sh
"$ADB" shell am start -n ao.ceramica.spike/.MainActivity --es backend gpu --ez constrained false
"$ADB" logcat -s CeramicaSpike     # ends with DONE
"$ADB" pull $D/results-gpu.json
```

`t*` clips in `testdata/` are synthetic (edge-tts), `p*` clips are Paulo's.
