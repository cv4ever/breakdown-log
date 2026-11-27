package ao.ceramica.ocorrencias.ui

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.MediaPlayer
import android.os.Build
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ao.ceramica.ocorrencias.Graph
import ao.ceramica.ocorrencias.L10n
import ao.ceramica.ocorrencias.R
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import ao.ceramica.ocorrencias.data.Recording
import ao.ceramica.ocorrencias.speech.AudioFiles
import ao.ceramica.ocorrencias.speech.MODELS_BYTES
import ao.ceramica.ocorrencias.speech.ModelState
import ao.ceramica.ocorrencias.speech.gb
import kotlinx.coroutines.delay

/** The microphone inside a text field: tap to speak, tap again to stop; the words are added to the field. */
@Composable
fun Dictate(vm: FormViewModel, field: String) {
    val context = LocalContext.current
    val state by vm.dictation.collectAsStateWithLifecycle()
    var androidListening by remember { mutableStateOf(false) }
    val mine = state?.field == field
    fun begin() {
        if (vm.modelsReady) vm.startDictation(field)
        else {
            androidListening = true
            androidDictation(context, onText = { vm.dictated(field, it) }, onEnd = { androidListening = false })
        }
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { if (it) begin() }
    when {
        mine && state?.transcribing == true -> CircularProgressIndicator(Modifier.size(22.dp), color = Palette.primary, strokeWidth = 2.dp)
        mine || androidListening -> IconButton({ if (mine) vm.stopDictation() }) { Icon(Icon.stop, stringResource(R.string.dictate_stop), tint = Palette.open) }
        else -> IconButton({
            if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) begin()
            else permission.launch(Manifest.permission.RECORD_AUDIO)
        }, enabled = state == null) { Icon(Icon.mic, stringResource(R.string.dictate), tint = Palette.primary) }
    }
}

/** Android's own recognizer, offline when the Portuguese pack is installed; it stops by itself after a pause. */
private fun androidDictation(context: Context, onText: (String) -> Unit, onEnd: () -> Unit) {
    if (!SpeechRecognizer.isRecognitionAvailable(context)) {
        onEnd()
        return
    }
    val recognizer = SpeechRecognizer.createSpeechRecognizer(context)
    recognizer.setRecognitionListener(object : RecognitionListener {
        override fun onResults(results: Bundle) {
            results.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.let(onText)
            finish()
        }
        override fun onError(error: Int) = finish()
        private fun finish() {
            recognizer.destroy()
            onEnd()
        }
        override fun onReadyForSpeech(params: Bundle?) = Unit
        override fun onBeginningOfSpeech() = Unit
        override fun onRmsChanged(rmsdB: Float) = Unit
        override fun onBufferReceived(buffer: ByteArray?) = Unit
        override fun onEndOfSpeech() = Unit
        override fun onPartialResults(partialResults: Bundle?) = Unit
        override fun onEvent(eventType: Int, params: Bundle?) = Unit
    })
    recognizer.startListening(
        Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, if (L10n.language == "pt") "pt-PT" else L10n.locale.toLanguageTag())
            .putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true),
    )
}

/** "Ouvir e ler a gravação original": a player and the words per recording, folded by default. */
@Composable
fun Recordings(recordings: List<Recording>, files: AudioFiles) {
    if (recordings.isEmpty()) return
    var open by remember { mutableStateOf(false) }
    Column(Modifier.padding(top = 8.dp)) {
        Text(
            pluralStringResource(R.plurals.recordings_open, recordings.size, recordings.size),
            Modifier.fillMaxWidth().clickable { open = !open }.heightIn(min = 48.dp).padding(vertical = 12.dp),
            color = Palette.primary, fontWeight = FontWeight.Medium,
        )
        if (open) recordings.forEach { r ->
            Player(files.file(r.id), r.seconds)
            Text("“${r.transcript}”", Modifier.padding(top = 8.dp, bottom = 12.dp), fontStyle = FontStyle.Italic, color = Palette.inkVariant)
        }
    }
}

@Composable
private fun Player(file: java.io.File, seconds: Int) {
    var player by remember { mutableStateOf<MediaPlayer?>(null) }
    var playing by remember { mutableStateOf(false) }
    var progress by remember { mutableFloatStateOf(0f) }
    DisposableEffect(file) { onDispose { player?.release() } }
    LaunchedEffect(playing) {
        while (playing) {
            player?.let { if (it.duration > 0) progress = it.currentPosition / it.duration.toFloat() }
            delay(200)
        }
    }
    Row(
        Modifier.fillMaxWidth().clip(CircleShape).background(Palette.surface1).padding(start = 8.dp, end = 14.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(44.dp).clip(CircleShape).background(Palette.primaryContainer).clickable(enabled = file.exists()) {
                val p = player ?: MediaPlayer().apply {
                    setDataSource(file.path)
                    prepare()
                    setOnCompletionListener { playing = false; progress = 1f }
                }.also { player = it }
                if (playing) p.pause() else p.start()
                playing = !playing
            },
            contentAlignment = Alignment.Center,
        ) { Icon(if (playing) Icon.pause else Icon.play, stringResource(if (playing) R.string.pause else R.string.listen), Modifier.size(20.dp), tint = Palette.ink) }
        if (file.exists()) LinearProgressIndicator({ progress }, Modifier.weight(1f).padding(horizontal = 10.dp).height(4.dp), color = Palette.primary, trackColor = Palette.outline, drawStopIndicator = {})
        else Text(stringResource(R.string.audio_pending), Modifier.weight(1f).padding(horizontal = 10.dp), fontSize = 14.sp, color = Palette.inkVariant)
        Text("${seconds / 60}:%02d".format(seconds % 60), fontSize = 14.sp, color = Palette.inkVariant)
    }
}

/** Download and removal of the 3.3 GB of speech models. Reached from the menu, only on phones that can run them. */
@Composable
fun VoiceScreen(graph: Graph, onBack: () -> Unit) {
    val state by graph.models.state.collectAsStateWithLifecycle(ModelState.Missing)
    var mobile by remember { mutableStateOf(false) }
    val notifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { graph.models.startDownload(mobile) }
    val context = LocalContext.current
    Column(Modifier.fillMaxSize().background(Palette.surface)) {
        Row(Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onBack) { Icon(Icon.back, stringResource(R.string.back)) }
            Text(stringResource(R.string.voice_title), style = MaterialTheme.typography.titleLarge)
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Text(
                stringResource(R.string.voice_intro, gb(MODELS_BYTES)),
                fontSize = 16.sp, lineHeight = 23.sp,
            )
            when (val s = state) {
                ModelState.Ready -> {
                    Text(stringResource(R.string.voice_ready), color = Palette.done, fontWeight = FontWeight.SemiBold)
                    TextButton({ graph.models.delete() }) { Text(stringResource(R.string.voice_delete, gb(MODELS_BYTES)), color = Palette.open) }
                }
                is ModelState.Downloading -> {
                    LinearProgressIndicator({ s.done / s.total.toFloat() }, Modifier.fillMaxWidth().height(8.dp).clip(CircleShape), color = Palette.done, trackColor = Palette.surface2, drawStopIndicator = {})
                    Text(
                        stringResource(R.string.voice_progress, gb(s.done), gb(s.total)) + if (s.waitingForWifi) " · " + stringResource(R.string.voice_waiting_wifi) else "",
                        color = Palette.inkVariant,
                    )
                    TextButton({ graph.models.cancelDownload() }) { Text(stringResource(R.string.voice_stop), color = Palette.primary) }
                }
                is ModelState.Missing, is ModelState.Failed -> {
                    if (s is ModelState.Failed) Text(s.message, color = Palette.open)
                    Text(stringResource(R.string.voice_free_space, gb(graph.models.freeBytes())), color = Palette.inkVariant)
                    val fits = graph.models.enoughSpace()
                    if (!fits) Text(stringResource(R.string.voice_no_space, gb(graph.models.spaceShort())), color = Palette.open)
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { mobile = !mobile }) {
                        Checkbox(mobile, { mobile = it })
                        Text(stringResource(R.string.voice_mobile_data, gb(MODELS_BYTES)))
                    }
                    InkButton(stringResource(R.string.voice_download), {
                        if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                            notifications.launch(Manifest.permission.POST_NOTIFICATIONS)
                        } else graph.models.startDownload(mobile)
                    }, Modifier.fillMaxWidth(), icon = Icon.download, enabled = fits)
                    Text(stringResource(if (mobile) R.string.voice_now else R.string.voice_on_wifi), fontSize = 14.sp, color = Palette.inkVariant)
                }
            }
        }
    }
}
