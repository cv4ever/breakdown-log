package ao.ceramica.spike

import android.app.Activity
import android.os.Bundle
import android.os.Debug
import android.os.SystemClock
import android.util.Log
import android.view.WindowManager
import android.widget.ScrollView
import android.widget.TextView
import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Content
import com.google.ai.edge.litertlm.Contents
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.ExperimentalApi
import com.google.ai.edge.litertlm.ExperimentalFlags
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import com.google.ai.edge.litertlm.ResponseFormat
import com.google.ai.edge.litertlm.SamplerConfig
import com.k2fsa.sherpa.onnx.FeatureConfig
import com.k2fsa.sherpa.onnx.OfflineModelConfig
import com.k2fsa.sherpa.onnx.OfflineRecognizer
import com.k2fsa.sherpa.onnx.OfflineRecognizerConfig
import com.k2fsa.sherpa.onnx.OfflineTransducerModelConfig
import com.k2fsa.sherpa.onnx.WaveReader
import java.io.File
import kotlin.concurrent.thread
import org.json.JSONArray
import org.json.JSONObject

/**
 * Throwaway milestone-0 spike: transcribes every WAV in files/audio with Parakeet v3
 * (sherpa-onnx), fills the logbook fields with Gemma 4 E2B (LiteRT-LM), and writes
 * timings and peak memory to files/results-<backend>.json.
 *
 * Driven over adb: am start -n ao.ceramica.spike/.MainActivity --es backend cpu|gpu
 */
class MainActivity : Activity() {
    private lateinit var logView: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        logView = TextView(this).apply { setPadding(32, 96, 32, 32); textSize = 12f }
        setContentView(ScrollView(this).apply { addView(logView) })
        val backend = intent.getStringExtra("backend") ?: "cpu"
        val constrained = intent.getBooleanExtra("constrained", true)
        thread(name = "spike") {
            try {
                run(backend, constrained)
            } catch (t: Throwable) {
                log("FAILED: ${Log.getStackTraceString(t)}")
            }
        }
    }

    private fun log(line: String) {
        Log.i(TAG, line)
        runOnUiThread { logView.append(line + "\n") }
    }

    @OptIn(ExperimentalApi::class)
    private fun run(backendName: String, constrained: Boolean) {
        val root = getExternalFilesDir(null)!!
        val models = File(root, "models")
        val clips = File(root, "audio").listFiles { f -> f.extension == "wav" }!!.sortedBy { it.name }
        val memory = MemorySampler().also { it.start() }
        val result = JSONObject().put("backend", backendName).put("constrained", constrained)
        log("Spike: ${clips.size} clips, LLM backend $backendName, constrained=$constrained")

        // Speech to text.
        val parakeet = File(models, "parakeet")
        var t0 = SystemClock.elapsedRealtime()
        val recognizer = OfflineRecognizer(
            assetManager = null,
            config = OfflineRecognizerConfig(
                featConfig = FeatureConfig(sampleRate = 16000, featureDim = 80),
                modelConfig = OfflineModelConfig(
                    transducer = OfflineTransducerModelConfig(
                        encoder = File(parakeet, "encoder.int8.onnx").path,
                        decoder = File(parakeet, "decoder.int8.onnx").path,
                        joiner = File(parakeet, "joiner.int8.onnx").path,
                    ),
                    tokens = File(parakeet, "tokens.txt").path,
                    modelType = "nemo_transducer",
                    numThreads = ASR_THREADS,
                ),
                decodingMethod = "greedy_search",
            ),
        )
        val asrLoadMs = SystemClock.elapsedRealtime() - t0
        log("Parakeet loaded in $asrLoadMs ms, RSS ${memory.currentMb()} MB")
        result.put("asr_load_ms", asrLoadMs).put("asr_threads", ASR_THREADS)

        val transcripts = clips.map { clip ->
            val wave = WaveReader.readWave(clip.path)
            val audioSeconds = wave.samples.size / wave.sampleRate.toDouble()
            t0 = SystemClock.elapsedRealtime()
            val stream = recognizer.createStream()
            stream.acceptWaveform(wave.samples, wave.sampleRate)
            recognizer.decode(stream)
            val text = recognizer.getResult(stream).text.trim()
            stream.release()
            val ms = SystemClock.elapsedRealtime() - t0
            log("ASR ${clip.name} (${"%.1f".format(audioSeconds)} s audio) in $ms ms: $text")
            Triple(clip, audioSeconds, text to ms)
        }
        result.put("rss_after_asr_mb", memory.currentMb())

        // Form filling. Parakeet stays loaded, as it would in the app.
        ExperimentalFlags.enableBenchmark = true
        t0 = SystemClock.elapsedRealtime()
        val engine = Engine(
            EngineConfig(
                modelPath = File(models, "gemma-4-E2B-it.litertlm").path,
                backend = if (backendName == "gpu") Backend.GPU() else Backend.CPU(),
                cacheDir = cacheDir.path,
            ),
        )
        engine.initialize()
        val llmLoadMs = SystemClock.elapsedRealtime() - t0
        log("Gemma loaded in $llmLoadMs ms, RSS ${memory.currentMb()} MB")
        result.put("llm_load_ms", llmLoadMs)

        val rows = JSONArray()
        for ((clip, audioSeconds, asr) in transcripts) {
            val (text, asrMs) = asr
            t0 = SystemClock.elapsedRealtime()
            val raw = engine.createConversation(
                ConversationConfig(
                    systemInstruction = Contents.of(SYSTEM_PROMPT),
                    samplerConfig = SamplerConfig(topK = 1, topP = 1.0, temperature = 0.0, seed = 0),
                    maxOutputToken = 400,
                    enableResponseFormat = constrained,
                ),
            ).use { conversation ->
                val reply = if (constrained) {
                    conversation.sendMessage(text, responseFormat = ResponseFormat.json(SCHEMA))
                } else {
                    conversation.sendMessage(text)
                }
                val bench = conversation.getBenchmarkInfo()
                log("  prefill ${bench.lastPrefillTokenCount} tok @ ${"%.0f".format(bench.lastPrefillTokensPerSecond)}/s, decode ${bench.lastDecodeTokenCount} tok @ ${"%.1f".format(bench.lastDecodeTokensPerSecond)}/s")
                reply.contents.contents.filterIsInstance<Content.Text>().joinToString("") { it.text }
            }
            val llmMs = SystemClock.elapsedRealtime() - t0
            log("LLM ${clip.name} in $llmMs ms: $raw")
            rows.put(
                JSONObject()
                    .put("id", clip.nameWithoutExtension)
                    .put("audio_s", audioSeconds)
                    .put("transcript", text)
                    .put("asr_ms", asrMs)
                    .put("llm_raw", raw)
                    .put("llm_ms", llmMs)
                    .put("stop_to_form_ms", asrMs + llmMs),
            )
        }
        result.put("clips", rows)

        engine.close()
        recognizer.release()
        memory.stop()
        val pss = Debug.MemoryInfo().also { Debug.getMemoryInfo(it) }
        result.put("peak_rss_mb", memory.peakMb())
            .put("vm_hwm_mb", MemorySampler.statusMb("VmHWM"))
            .put("pss_at_end_mb", pss.totalPss / 1024)
        File(root, "results-$backendName.json").writeText(result.toString(2))
        log("DONE peak RSS ${memory.peakMb()} MB, VmHWM ${MemorySampler.statusMb("VmHWM")} MB")
    }

    companion object {
        private const val TAG = "CeramicaSpike"
        private const val ASR_THREADS = 4

        private val SECTORS = listOf(
            "Fabricação", "Estufa", "Carga de vagonas", "Entrada forno", "Forno", "Saída forno", "Descarga",
        )

        val SYSTEM_PROMPT = """
            És o assistente do livro de ocorrências de uma fábrica de cerâmica em Angola.
            Recebes a transcrição de uma gravação em que o chefe de manutenção descreve uma avaria.
            Responde só com um objeto JSON com estas chaves:
            - "sector": um destes valores exactos: ${SECTORS.joinToString(", ") { "\"$it\"" }}; null se não for dito.
            - "machine": nome curto da máquina ou equipamento, como foi dito; null se não for dito.
            - "type": "Mecânica" ou "Eléctrica"; null se não for dito nem for claro.
            - "event": o que aconteceu, numa frase curta.
            - "fault": a causa da avaria, numa frase curta; null se não for dita.
            - "fix": o que foi feito para resolver; null se ainda não está resolvido.
            - "downtime_min": tempo de paragem em minutos, número inteiro; null se não for dito.
            Usa só o que está na transcrição. Não inventes valores.
        """.trimIndent()

        private val SCHEMA = """
            {"type":"object","properties":{
              "sector":{"type":["string","null"],"enum":[${SECTORS.joinToString(",") { "\"$it\"" }},null]},
              "machine":{"type":["string","null"]},
              "type":{"type":["string","null"],"enum":["Mecânica","Eléctrica",null]},
              "event":{"type":["string","null"]},
              "fault":{"type":["string","null"]},
              "fix":{"type":["string","null"]},
              "downtime_min":{"type":["integer","null"]}
            },"required":["sector","machine","type","event","fault","fix","downtime_min"]}
        """.trimIndent()
    }
}

/** Samples this process's resident memory every 100 ms; native model memory included. */
private class MemorySampler {
    @Volatile private var running = true
    @Volatile private var peakKb = 0L
    private lateinit var worker: Thread

    fun start() {
        worker = thread(name = "memory", isDaemon = true) {
            while (running) {
                peakKb = maxOf(peakKb, statusKb("VmRSS"))
                Thread.sleep(100)
            }
        }
    }

    fun stop() {
        running = false
        worker.join()
    }

    fun peakMb() = peakKb / 1024
    fun currentMb() = statusKb("VmRSS") / 1024

    companion object {
        fun statusKb(key: String): Long =
            File("/proc/self/status").readLines().first { it.startsWith("$key:") }
                .split(Regex("\\s+"))[1].toLong()

        fun statusMb(key: String) = statusKb(key) / 1024
    }
}
