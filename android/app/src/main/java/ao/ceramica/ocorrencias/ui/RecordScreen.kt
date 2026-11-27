package ao.ceramica.ocorrencias.ui

import android.Manifest
import android.content.pm.PackageManager
import android.util.Log
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import ao.ceramica.ocorrencias.Graph
import ao.ceramica.ocorrencias.L10n
import ao.ceramica.ocorrencias.R
import androidx.compose.ui.res.stringResource
import ao.ceramica.ocorrencias.data.Entry
import ao.ceramica.ocorrencias.data.Recording
import ao.ceramica.ocorrencias.speech.Fill
import ao.ceramica.ocorrencias.speech.FormFill
import ao.ceramica.ocorrencias.speech.LiveTranscription
import ao.ceramica.ocorrencias.speech.SayItem
import ao.ceramica.ocorrencias.speech.encodeM4a
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import ao.ceramica.ocorrencias.speech.readPcm
import kotlinx.coroutines.withContext
import java.util.UUID

/** What a recording produced, for the form to review. */
data class RecordingOutcome(
    val mode: FormMode,
    val entryId: String?,
    val recording: Recording,
    val fill: Fill?,
    val startedAt: Long,
    /** Measured from the tap on stop: text ready, form filled. */
    val transcribeMillis: Long,
    val fillMillis: Long,
)

data class RecordUi(
    val phase: Phase = Phase.RECORDING,
    val seconds: Int = 0,
    val levels: List<Float> = List(30) { 0f },
    val text: String = "",
    val speaking: Boolean = false,
    val heard: Set<SayItem> = emptySet(),
    val step: Int = 0,
) {
    enum class Phase { RECORDING, PROCESSING, DONE, EMPTY }
}

class RecordViewModel(private val graph: Graph, val mode: FormMode, private val entryId: String?) : ViewModel() {
    val ui = MutableStateFlow(RecordUi())
    val items = if (mode == FormMode.FIX) SayItem.forFix else SayItem.forNew
    private val pcm = graph.audio.newPcm()
    private val recordingId = UUID.randomUUID().toString()
    private val startedAt = System.currentTimeMillis()
    private var live: LiveTranscription? = null
    private var captureJob: Job? = null
    private var started = false
    private var entry: Entry? = null

    fun start() {
        if (started) return
        started = true
        val transcription = LiveTranscription(graph.speech, viewModelScope).also { live = it }
        // Gemma takes a few seconds to load; it does so while the person speaks.
        viewModelScope.launch { graph.speech.warmUpForm() }
        if (entryId != null) viewModelScope.launch { entry = graph.repo.observeEntry(entryId).first()?.entry }
        captureJob = viewModelScope.launch {
            graph.capture.capture(pcm) { chunk, level ->
                transcription.accept(chunk)
                ui.update { it.copy(levels = it.levels.drop(1) + level) }
            }
        }
        viewModelScope.launch {
            while (ui.value.phase == RecordUi.Phase.RECORDING) {
                ui.update { it.copy(seconds = ((System.currentTimeMillis() - startedAt) / 1000).toInt()) }
                delay(250)
            }
        }
        viewModelScope.launch {
            transcription.text.collect { t -> ui.update { it.copy(text = t, heard = SayItem.heard(items, t)) } }
        }
        viewModelScope.launch { transcription.speaking.collect { s -> ui.update { it.copy(speaking = s) } } }
    }

    /** Stops recording, transcribes it, fills the form. Returns null when nothing was heard. */
    suspend fun stop(): RecordingOutcome? {
        val stoppedAt = System.currentTimeMillis()
        ui.update { it.copy(phase = RecordUi.Phase.PROCESSING, step = 0) }
        captureJob?.cancelAndJoin()
        val seconds = ((stoppedAt - startedAt) / 1000).toInt()
        live!!.close()
        val samples = withContext(Dispatchers.IO) { readPcm(pcm) }
        val encoded = viewModelScope.async(Dispatchers.IO) { runCatching { encodeM4a(pcm, graph.audio.file(recordingId)) }.also { pcm.delete() } }
        // The live text cuts at pauses and loses context (a lone "Android" came out as English); the
        // whole recording in one pass reads like the spike measured. Very long ones keep the live text.
        val transcript = if (seconds <= WHOLE_PASS_MAX_SECONDS) graph.speech.transcribe(samples) else ui.value.text
        val transcribeMillis = System.currentTimeMillis() - stoppedAt
        if (transcript.isBlank()) {
            encoded.await()
            graph.audio.file(recordingId).delete()
            ui.update { it.copy(phase = RecordUi.Phase.EMPTY) }
            return null
        }
        ui.update { it.copy(step = 1, text = transcript) }
        val prompt = if (mode == FormMode.FIX) FormFill.fixPrompt(entry?.machine, entry?.fault, lang = L10n.language)
        else FormFill.newEntryPrompt(graph.repo.recentMachinesAll(), lang = L10n.language)
        val result = runCatching { graph.speech.fill(prompt, transcript) }
            .onFailure { Log.e("Record", "form fill failed", it) }.getOrNull()
        ui.update { it.copy(step = 2) }
        encoded.await().onFailure { Log.e("Record", "AAC encoding failed", it) }
        val outcome = RecordingOutcome(
            mode, entryId, Recording(recordingId, seconds, transcript), result?.fill?.let { FormFill.checkedAgainst(it, transcript) }, startedAt,
            transcribeMillis, System.currentTimeMillis() - stoppedAt,
        )
        // One line each, for docs/milestone-2.md's measurements from logcat.
        Log.i("Record", "transcript: $transcript")
        Log.i("Record", "stop to form ${outcome.fillMillis} ms (text ${outcome.transcribeMillis} ms, ${result?.backend}): ${result?.raw?.replace('\n', ' ')}")
        ui.update { it.copy(step = 3, phase = RecordUi.Phase.DONE) }
        return outcome
    }

    private companion object {
        const val WHOLE_PASS_MAX_SECONDS = 300
    }

    /** Leaves without saving: the audio and its text are thrown away. */
    fun discard() {
        captureJob?.cancel()
        pcm.delete()
        graph.audio.file(recordingId).delete()
    }

    override fun onCleared() {
        captureJob?.cancel()
        pcm.delete()
    }
}

private val Dark = Color(0xFF1D1E21)
private val OnDark = Color(0xFFF5F2ED)
private val MutedOnDark = Color(0xFFA39D93)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RecordScreen(vm: RecordViewModel, onDone: (RecordingOutcome) -> Unit, onTypeInstead: () -> Unit, onRetry: () -> Unit, onCancel: () -> Unit) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) vm.start() else onTypeInstead()
    }
    LaunchedEffect(Unit) {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) vm.start()
        else permission.launch(Manifest.permission.RECORD_AUDIO)
    }
    BackHandler {
        if (ui.phase == RecordUi.Phase.RECORDING) {
            vm.discard()
            onCancel()
        }
    }
    fun stop() = scope.launch { vm.stop()?.let(onDone) }

    Column(Modifier.fillMaxSize().background(Dark)) {
        if (ui.phase == RecordUi.Phase.EMPTY) {
            Column(Modifier.fillMaxSize().padding(32.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                Text(stringResource(R.string.rec_silence), color = OnDark, fontFamily = Display, fontSize = 24.sp)
                Text(stringResource(R.string.rec_silence_hint), Modifier.padding(top = 8.dp, bottom = 24.dp), color = MutedOnDark)
                InkButton(stringResource(R.string.rec_again), onRetry, Modifier.fillMaxWidth(), icon = Icon.mic)
                TextButton(onTypeInstead) { Text(stringResource(R.string.rec_type_instead), color = Palette.primaryContainer, fontWeight = FontWeight.SemiBold) }
            }
            return@Column
        }
        if (ui.phase != RecordUi.Phase.RECORDING) {
            Processing(ui.step)
            return@Column
        }
        Row(Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(start = 20.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            val blink by rememberInfiniteTransition(label = "dot").animateFloat(1f, 0.25f, infiniteRepeatable(tween(600), RepeatMode.Reverse), label = "dot")
            Box(Modifier.size(10.dp).alpha(blink).clip(CircleShape).background(Color(0xFFFF5A4A)))
            Text(stringResource(if (vm.mode == FormMode.FIX) R.string.rec_recording_fix else R.string.rec_recording), Modifier.padding(start = 8.dp).weight(1f), color = OnDark, fontWeight = FontWeight.Medium)
            IconButton({ vm.discard(); onCancel() }) { Icon(Icon.close, stringResource(R.string.rec_cancel), tint = OnDark) }
        }
        Column(Modifier.weight(1f).padding(horizontal = 24.dp)) {
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Color.White.copy(alpha = 0.07f)).padding(horizontal = 14.dp, vertical = 12.dp)) {
                val all = ui.heard.size == vm.items.size
                Row(Modifier.fillMaxWidth().padding(bottom = 10.dp)) {
                    Text(stringResource(if (all) R.string.rec_all_said else R.string.rec_say), Modifier.weight(1f), color = Color.White, fontWeight = FontWeight.SemiBold)
                    Text(stringResource(R.string.rec_said_count, ui.heard.size, vm.items.size), color = Color(0xFFD8D3CA))
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    vm.items.forEach { item -> SayChip(stringResource(item.label), item in ui.heard) }
                }
            }
            Text(
                "%d:%02d".format(ui.seconds / 60, ui.seconds % 60), Modifier.fillMaxWidth().padding(top = 24.dp, bottom = 4.dp),
                color = OnDark, fontSize = 56.sp, fontFamily = Display, textAlign = TextAlign.Center,
            )
            Wave(ui.levels)
            val text = ui.text + if (ui.speaking) " …" else ""
            Text(
                text.ifBlank { stringResource(R.string.rec_listening) },
                Modifier.weight(1f).padding(top = 20.dp).verticalScroll(rememberScrollState(), reverseScrolling = true),
                color = if (ui.text.isBlank()) Color(0xFF9D978D) else OnDark, fontSize = 18.sp, lineHeight = 28.sp,
            )
        }
        Column(Modifier.fillMaxWidth().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(
                Modifier.size(84.dp).clip(CircleShape).background(Palette.primaryContainer).clickable { stop() },
                contentAlignment = Alignment.Center,
            ) { Box(Modifier.size(28.dp).clip(RoundedCornerShape(6.dp)).background(Palette.ink)) }
            Text(stringResource(R.string.rec_stop), Modifier.padding(top = 10.dp), color = OnDark, fontWeight = FontWeight.Medium)
            TextButton({ vm.discard(); onTypeInstead() }) {
                Icon(Icon.pencil, null, Modifier.size(20.dp), tint = Palette.primaryContainer)
                Text(stringResource(R.string.rec_type_instead), Modifier.padding(start = 6.dp), color = Palette.primaryContainer, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
private fun SayChip(label: String, done: Boolean) {
    val shape = CircleShape
    Row(
        Modifier.height(32.dp).clip(shape)
            .background(if (done) Palette.primaryContainer else Color.Transparent)
            .border(1.dp, if (done) Palette.primaryContainer else Color.White.copy(alpha = 0.2f), shape)
            .padding(start = 6.dp, end = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(20.dp).clip(CircleShape).background(if (done) Palette.ink else Color.Transparent)
                .border(1.5.dp, if (done) Palette.ink else Color.White.copy(alpha = 0.4f), CircleShape),
            contentAlignment = Alignment.Center,
        ) { if (done) Icon(Icon.check, null, Modifier.size(13.dp), tint = Palette.primaryContainer) }
        Text(label, Modifier.padding(start = 6.dp), color = if (done) Palette.ink else Color(0xFFD8D3CA), fontSize = 14.sp)
    }
}

@Composable
private fun Wave(levels: List<Float>) {
    Row(Modifier.fillMaxWidth().height(64.dp), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
        levels.forEach { l ->
            Box(Modifier.padding(horizontal = 2.dp).width(5.dp).height((4 + l * 56).dp).clip(RoundedCornerShape(3.dp)).background(Palette.primaryContainer))
        }
    }
}

@Composable
private fun Processing(step: Int) {
    val steps = listOf(stringResource(R.string.rec_step_transcribe), stringResource(R.string.rec_step_summarise), stringResource(R.string.rec_step_fill))
    Column(Modifier.fillMaxSize().background(Palette.surface).padding(32.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        CircularProgressIndicator(color = Palette.primary)
        Text(stringResource(R.string.rec_preparing), Modifier.padding(top = 24.dp, bottom = 20.dp), fontFamily = Display, fontSize = 24.sp)
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            steps.forEachIndexed { i, label ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val done = i < step
                    Box(
                        Modifier.size(26.dp).clip(CircleShape).background(if (done) Palette.done else Color.Transparent)
                            .border(2.dp, if (done) Palette.done else if (i == step) Palette.primary else Palette.outline, CircleShape),
                        contentAlignment = Alignment.Center,
                    ) { if (done) Icon(Icon.check, null, Modifier.size(16.dp), tint = Color.White) }
                    Text(label, Modifier.padding(start = 12.dp), color = if (i <= step) Palette.ink else Palette.inkVariant, fontWeight = if (i == step) FontWeight.Medium else null)
                }
            }
        }
        Spacer(Modifier.height(8.dp))
    }
}
