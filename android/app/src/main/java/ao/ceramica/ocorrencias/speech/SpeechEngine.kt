package ao.ceramica.ocorrencias.speech

import android.util.Log
import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Content
import com.google.ai.edge.litertlm.Contents
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import com.google.ai.edge.litertlm.SamplerConfig
import com.k2fsa.sherpa.onnx.FeatureConfig
import com.k2fsa.sherpa.onnx.OfflineModelConfig
import com.k2fsa.sherpa.onnx.OfflineRecognizer
import com.k2fsa.sherpa.onnx.OfflineRecognizerConfig
import com.k2fsa.sherpa.onnx.OfflineTransducerModelConfig
import com.k2fsa.sherpa.onnx.SileroVadModelConfig
import com.k2fsa.sherpa.onnx.Vad
import com.k2fsa.sherpa.onnx.VadModelConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

data class FillResult(val fill: Fill?, val raw: String, val millis: Long, val backend: String)

/**
 * The on-device speech models: Parakeet for text, Silero for pauses, Gemma for the form.
 * Each loads on first use and stays until [release]; together they hold about 1.9 GB.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class SpeechEngine(private val models: ModelStore, private val cacheDir: File) {
    /** Parakeet is not thread-safe; every decode runs here, one at a time. */
    private val asr = Dispatchers.Default.limitedParallelism(1)
    private val llmLock = Mutex()
    private var recognizer: OfflineRecognizer? = null
    private var llm: Engine? = null
    private var llmBackend = ""

    private fun path(p: String) = models.file(p).path

    suspend fun transcribe(samples: FloatArray): String = withContext(asr) {
        if (samples.size < SAMPLE_RATE / 4) return@withContext ""
        val r = recognizer ?: OfflineRecognizer(
            assetManager = null,
            config = OfflineRecognizerConfig(
                featConfig = FeatureConfig(sampleRate = SAMPLE_RATE, featureDim = 80),
                modelConfig = OfflineModelConfig(
                    transducer = OfflineTransducerModelConfig(
                        encoder = path("parakeet/encoder.int8.onnx"),
                        decoder = path("parakeet/decoder.int8.onnx"),
                        joiner = path("parakeet/joiner.int8.onnx"),
                    ),
                    tokens = path("parakeet/tokens.txt"),
                    modelType = "nemo_transducer",
                    numThreads = 4,
                ),
                decodingMethod = "greedy_search",
            ),
        ).also { recognizer = it }
        val stream = r.createStream()
        try {
            stream.acceptWaveform(samples, SAMPLE_RATE)
            r.decode(stream)
            r.getResult(stream).text.trim()
        } finally {
            stream.release()
        }
    }

    /** Loads Parakeet now, so the first words appear without a delay. */
    suspend fun warmUpSpeech() = withContext(asr) { if (recognizer == null) transcribe(FloatArray(SAMPLE_RATE / 2)) }

    fun newVad() = Vad(
        assetManager = null,
        config = VadModelConfig(
            sileroVadModelConfig = SileroVadModelConfig(
                model = path("silero_vad.onnx"), threshold = 0.5f, minSilenceDuration = 0.4f,
                minSpeechDuration = 0.25f, windowSize = VAD_WINDOW, maxSpeechDuration = 15f,
            ),
            sampleRate = SAMPLE_RATE, numThreads = 1,
        ),
    )

    /** Loads Gemma, on the GPU when the phone allows it. Safe to call again while loading. */
    suspend fun warmUpForm() = llmLock.withLock { engine() }

    private suspend fun engine(): Engine = llm ?: withContext(Dispatchers.Default) {
        val model = path("gemma-4-E2B-it.litertlm")
        val gpu = runCatching { Engine(EngineConfig(model, Backend.GPU(), cacheDir = cacheDir.path)).apply { initialize() } }
        gpu.exceptionOrNull()?.let { Log.w(TAG, "GPU backend unavailable, using CPU", it) }
        llmBackend = if (gpu.isSuccess) "gpu" else "cpu"
        gpu.getOrNull() ?: Engine(EngineConfig(model, Backend.CPU(), cacheDir = cacheDir.path)).apply { initialize() }
    }.also { llm = it }

    suspend fun fill(systemPrompt: String, transcript: String): FillResult = llmLock.withLock {
        val engine = engine()
        withContext(Dispatchers.Default) {
            val start = System.currentTimeMillis()
            val raw = engine.createConversation(
                ConversationConfig(
                    systemInstruction = Contents.of(systemPrompt),
                    samplerConfig = SamplerConfig(topK = 1, topP = 1.0, temperature = 0.0, seed = 0),
                    maxOutputToken = 400,
                ),
            ).use { c -> c.sendMessage(transcript).contents.contents.filterIsInstance<Content.Text>().joinToString("") { it.text } }
            FillResult(FormFill.parse(raw), raw, System.currentTimeMillis() - start, llmBackend)
        }
    }

    /** Frees both models; the next use loads them again (about 2 s and 5 s). */
    suspend fun release() {
        llmLock.withLock {
            llm?.close()
            llm = null
        }
        withContext(asr) {
            recognizer?.release()
            recognizer = null
        }
    }

    companion object {
        const val VAD_WINDOW = 512
        private const val TAG = "SpeechEngine"
    }
}

/**
 * Shows text while the person speaks: Silero cuts the speech at pauses and each piece is
 * transcribed as soon as it ends. It is for the screen only; the saved text is one pass over the whole recording.
 */
class LiveTranscription(private val engine: SpeechEngine, scope: CoroutineScope) {
    private val vad = engine.newVad()
    private val pending = FloatArray(SpeechEngine.VAD_WINDOW)
    private var filled = 0
    private val segments = Channel<FloatArray>(Channel.UNLIMITED)
    private val parts = mutableListOf<String>()
    private val textState = MutableStateFlow("")
    val text: StateFlow<String> = textState
    private val speakingState = MutableStateFlow(false)
    /** True while the person is talking; the screen shows "…" after the text. */
    val speaking: StateFlow<Boolean> = speakingState

    private val worker = scope.launch {
        for (s in segments) {
            val t = engine.transcribe(s)
            if (t.isNotEmpty()) {
                parts += t
                textState.value = parts.joinToString(" ")
            }
        }
    }

    /** Called from the capture thread with each chunk. */
    fun accept(chunk: FloatArray) {
        var i = 0
        while (i < chunk.size) {
            val n = minOf(pending.size - filled, chunk.size - i)
            chunk.copyInto(pending, filled, i, i + n)
            filled += n
            i += n
            if (filled == pending.size) {
                vad.acceptWaveform(pending.copyOf())
                filled = 0
                drain()
            }
        }
        speakingState.value = vad.isSpeechDetected()
    }

    private fun drain() {
        while (!vad.empty()) {
            segments.trySend(vad.front().samples)
            vad.pop()
        }
    }

    /** Ends the live text; the final text comes from one pass over the whole recording. */
    fun close() {
        segments.close()
        worker.cancel()
        vad.release()
        speakingState.value = false
    }
}
