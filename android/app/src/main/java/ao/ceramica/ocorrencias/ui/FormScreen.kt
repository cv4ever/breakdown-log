package ao.ceramica.ocorrencias.ui

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import ao.ceramica.ocorrencias.Graph
import ao.ceramica.ocorrencias.L10n
import ao.ceramica.ocorrencias.R
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import ao.ceramica.ocorrencias.data.Entry
import ao.ceramica.ocorrencias.data.Recording
import ao.ceramica.ocorrencias.speech.readPcm
import kotlinx.coroutines.cancelAndJoin
import ao.ceramica.ocorrencias.data.FaultType
import ao.ceramica.ocorrencias.data.Catalogs
import ao.ceramica.ocorrencias.data.Fields
import ao.ceramica.ocorrencias.data.Sector
import ao.ceramica.ocorrencias.data.formatDowntime
import coil3.compose.AsyncImage
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.util.UUID

enum class FormMode(@androidx.annotation.StringRes val title: Int) {
    NEW(R.string.form_new), EDIT(R.string.form_edit), FIX(R.string.form_fix),
}

data class Draft(
    val sector: Sector,
    val machine: String,
    val otherMachine: Boolean,
    val type: FaultType?,
    val title: String,
    val fault: String,
    val fix: String,
    val date: LocalDate,
    val time: LocalTime,
    val downtime: Int?,
    val open: Boolean,
    val photos: List<String>,
    val recording: Recording? = null,
    val fixRecording: Recording? = null,
    /** Fields the model filled and the person has not touched since: tagged "Da gravação". */
    val ai: Set<String> = emptySet(),
) {
    fun whenMillis() = date.atTime(time).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

    fun touched(field: String) = copy(ai = ai - field)

    /** Every field as an edit value; blank text clears the field. */
    fun values(): Map<String, JsonElement> {
        fun text(s: String) = s.trim().takeIf { it.isNotEmpty() }?.let(::JsonPrimitive) ?: JsonNull
        return mapOf(
            Fields.SECTOR to JsonPrimitive(sector.id),
            Fields.MACHINE to text(machine),
            Fields.TYPE to (type?.let { JsonPrimitive(it.id) } ?: JsonNull),
            Fields.TITLE to text(title),
            Fields.FAULT to text(fault),
            Fields.FIX to text(fix),
            Fields.WHEN to JsonPrimitive(java.time.Instant.ofEpochMilli(whenMillis()).toString()),
            Fields.DOWNTIME to (downtime?.let(::JsonPrimitive) ?: JsonNull),
            Fields.OPEN to JsonPrimitive(open),
            Fields.RECORDING to (recording?.toJson() ?: JsonNull),
            Fields.FIX_RECORDING to (fixRecording?.toJson() ?: JsonNull),
        )
    }

    companion object {
        fun of(e: Entry): Draft {
            val at = java.time.Instant.ofEpochMilli(e.whenMillis).atZone(ZoneId.systemDefault())
            return Draft(
                e.sector ?: Catalogs.current.value.sectors.first(), e.machine.orEmpty(), e.machine == null, e.type, e.title.orEmpty(), e.fault.orEmpty(),
                e.fix.orEmpty(), at.toLocalDate(), at.toLocalTime().withSecond(0).withNano(0), e.downtime, e.open, e.photos,
                e.recording, e.fixRecording,
            )
        }
    }
}

/** Fields counted in "n de 8 respondidos". */
private const val FIELD_COUNT = 8

class FormViewModel(private val graph: Graph, private val entryId: String?, val mode: FormMode, private val defaultSector: Sector?) : ViewModel() {
    val draft = MutableStateFlow<Draft?>(null)
    val machines = MutableStateFlow<List<String>>(emptyList())
    private var original: Draft? = null
    /** The form as it opened, recording included: leaving asks first only when something differs. */
    private var opened: Draft? = null
    private val addedPhotos = mutableListOf<String>()
    val photos get() = graph.photos

    /** Set when this form reviews a recording; the screen shows the AI note and the original audio. */
    var outcome: RecordingOutcome? = null
        private set

    init {
        viewModelScope.launch {
            var d = if (entryId != null) {
                Draft.of(graph.repo.observeEntry(entryId).first()!!.entry).also { original = it }
            } else {
                val sector = defaultSector ?: graph.repo.lastSector() ?: Catalogs.current.value.sectors.first()
                val machine = graph.repo.recentMachines(sector).firstOrNull().orEmpty()
                val now = LocalTime.now()
                Draft(
                    sector, machine, machine.isEmpty(), if (machine.isEmpty()) null else graph.repo.lastTypeOf(machine), "", "", "",
                    LocalDate.now(), LocalTime.of(now.hour, now.minute - now.minute % 5), null, true, emptyList(),
                )
            }
            graph.pendingRecording?.takeIf { it.entryId == entryId && it.mode == mode }?.let { o ->
                graph.pendingRecording = null
                outcome = o
                d = if (mode == FormMode.FIX) applyFix(d, o) else applyNew(d, o)
            }
            draft.value = d
            opened = d
            machines.value = graph.repo.recentMachines(d.sector)
        }
    }

    private suspend fun applyNew(base: Draft, o: RecordingOutcome): Draft {
        val f = o.fill
        val start = java.time.Instant.ofEpochMilli(o.startedAt).atZone(ZoneId.systemDefault())
        var d = base.copy(recording = o.recording, date = start.toLocalDate(), time = start.toLocalTime().let { LocalTime.of(it.hour, it.minute) })
        // Without a usable reply the words still go in, as the fault, for the person to tidy.
        if (f == null) return d.copy(fault = o.recording.transcript, ai = setOf(Fields.FAULT))
        val ai = mutableSetOf<String>()
        f.sector?.let { d = d.copy(sector = it); ai += Fields.SECTOR }
        f.machine?.let { said ->
            val known = graph.repo.recentMachinesAll().firstOrNull { it.equals(said, ignoreCase = true) } ?: said.replaceFirstChar { it.uppercase() }
            d = d.copy(machine = known, otherMachine = known !in graph.repo.recentMachines(d.sector))
            ai += Fields.MACHINE
        }
        val type = f.type ?: d.machine.takeIf { it.isNotBlank() }?.let { graph.repo.lastTypeOf(it) }
        if (f.type != null) ai += Fields.TYPE
        d = d.copy(type = type)
        f.title?.let { d = d.copy(title = it); ai += Fields.TITLE }
        f.fault?.let { d = d.copy(fault = it); ai += Fields.FAULT }
        f.fix?.let { d = d.copy(fix = it); ai += Fields.FIX }
        d = d.copy(open = f.fix == null)
        f.downtime?.let { d = d.copy(downtime = it); ai += Fields.DOWNTIME }
        f.daysAgo?.let { d = d.copy(date = LocalDate.now().minusDays(it.toLong())); ai += Fields.WHEN }
        f.time?.let { t -> d = d.copy(time = LocalTime.parse(t)); ai += Fields.WHEN }
        return d.copy(ai = ai)
    }

    private fun applyFix(base: Draft, o: RecordingOutcome): Draft {
        val f = o.fill
        var d = base.copy(fixRecording = o.recording)
        if (f?.fix == null) return d.copy(fix = o.recording.transcript, open = false, ai = setOf(Fields.FIX))
        val ai = mutableSetOf(Fields.FIX)
        d = d.copy(fix = f.fix, open = false)
        f.downtime?.let { d = d.copy(downtime = it); ai += Fields.DOWNTIME }
        if (base.fault.isBlank()) f.fault?.let { d = d.copy(fault = it); ai += Fields.FAULT }
        return d.copy(ai = ai)
    }

    fun update(change: (Draft) -> Draft) {
        draft.value = draft.value?.let(change)
    }

    fun setSector(s: Sector) = viewModelScope.launch {
        val recent = graph.repo.recentMachines(s)
        machines.value = recent
        val machine = recent.firstOrNull().orEmpty()
        update { it.copy(sector = s, machine = machine, otherMachine = machine.isEmpty(), ai = it.ai - Fields.SECTOR - Fields.MACHINE) }
    }

    fun setMachine(m: String) = viewModelScope.launch {
        val type = graph.repo.lastTypeOf(m)
        update { it.copy(machine = m, otherMachine = false, type = it.type ?: type, ai = it.ai - Fields.MACHINE) }
    }

    /** Text said into a field's microphone is added after what is already there. */
    fun dictated(field: String, text: String) = update { d ->
        fun add(old: String) = listOf(old.trim(), text.trim()).filter { it.isNotEmpty() }.joinToString(" ")
        when (field) {
            Fields.TITLE -> d.copy(title = add(d.title))
            Fields.FAULT -> d.copy(fault = add(d.fault))
            Fields.FIX -> d.copy(fix = add(d.fix), open = false)
            else -> d
        }.touched(field)
    }

    val audio get() = graph.audio
    val modelsReady get() = graph.models.ready.value

    /** The field whose microphone is on, and whether its words are being turned into text. */
    data class Dictation(val field: String, val transcribing: Boolean)

    val dictation = MutableStateFlow<Dictation?>(null)
    private var dictationJob: kotlinx.coroutines.Job? = null
    private var dictationPcm: java.io.File? = null

    /** Records for one field with Parakeet; the Android recognizer stands in when the models are not on the phone. */
    fun startDictation(field: String) {
        if (dictation.value != null) return
        val pcm = graph.audio.newPcm().also { dictationPcm = it }
        dictation.value = Dictation(field, transcribing = false)
        viewModelScope.launch { graph.speech.warmUpSpeech() }
        dictationJob = viewModelScope.launch { graph.capture.capture(pcm) { _, _ -> } }
    }

    fun stopDictation() = viewModelScope.launch {
        val d = dictation.value ?: return@launch
        dictationJob?.cancelAndJoin()
        dictation.value = d.copy(transcribing = true)
        val pcm = dictationPcm ?: return@launch
        val text = runCatching { graph.speech.transcribe(readPcm(pcm)) }.getOrDefault("")
        pcm.delete()
        if (text.isNotBlank()) dictated(d.field, text)
        dictation.value = null
    }

    override fun onCleared() {
        dictationJob?.cancel()
        dictationPcm?.delete()
    }

    fun addPhoto(uri: Uri, deleteAfter: java.io.File? = null) = viewModelScope.launch {
        val id = runCatching { graph.photos.import(uri) }.getOrNull()
        deleteAfter?.delete()
        if (id != null) {
            addedPhotos += id
            update { it.copy(photos = it.photos + id) }
        }
    }

    fun removePhoto(id: String) = update { it.copy(photos = it.photos - id) }

    /** Returns the message for the list, or null when nothing changed. */
    suspend fun save(): String? {
        val d = draft.value ?: return null
        val author = graph.edition.author.value ?: return null
        val id = entryId ?: UUID.randomUUID().toString()
        val now = d.values()
        val before = original?.values().orEmpty()
        val changes = LinkedHashMap<String, JsonElement>()
        for ((k, v) in now) if (original == null) { if (v != JsonNull) changes[k] = v } else if (before[k] != v) changes[k] = v
        val had = original?.photos.orEmpty().toSet()
        for (p in d.photos) if (p !in had) changes[Fields.photo(p)] = JsonPrimitive(true)
        for (p in had) if (p !in d.photos) changes[Fields.photo(p)] = JsonPrimitive(false)
        graph.repo.save(id, author, changes)
        // Photos removed again before saving were never recorded anywhere.
        addedPhotos.filter { it !in d.photos }.forEach(graph.photos::delete)
        if (changes.isEmpty()) return null
        return when {
            mode == FormMode.NEW -> L10n.s(if (d.open) R.string.saved_new_open else R.string.saved_new_solved, d.sector.label)
            original?.open == true && !d.open -> L10n.s(R.string.saved_fix)
            else -> L10n.s(R.string.saved_changes)
        }
    }

    /** A recording to review always counts: leaving throws its audio away. */
    fun hasChanges(): Boolean {
        val d = draft.value ?: return false
        val start = opened ?: return false
        return outcome != null || d.values() != start.values() || d.photos != start.photos
    }

    fun discard() {
        addedPhotos.forEach(graph.photos::delete)
        outcome?.let { graph.audio.file(it.recording.id).delete() }
    }

    suspend fun delete() {
        val id = entryId ?: return
        val author = graph.edition.author.value ?: return
        discard()
        graph.repo.delete(id, author)
    }
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
fun FormScreen(vm: FormViewModel, onDone: (String?) -> Unit, onDeleted: () -> Unit) {
    val draft by vm.draft.collectAsStateWithLifecycle()
    val machines by vm.machines.collectAsStateWithLifecycle()
    val d = draft ?: return
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var faultError by remember { mutableStateOf(false) }
    var pickDate by remember { mutableStateOf(false) }
    var pickTime by remember { mutableStateOf(false) }
    var cameraFile by remember { mutableStateOf<java.io.File?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }
    var confirmLeave by remember { mutableStateOf(false) }
    // Editing leaves the entry as it was; only a new entry is thrown away.
    val leaveLabel = stringResource(if (vm.mode == FormMode.NEW) R.string.discard else R.string.cancel)
    val faultFocus = remember { FocusRequester() }
    val fixFocus = remember { FocusRequester() }

    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val file = cameraFile ?: return@rememberLauncherForActivityResult
        if (ok) vm.addPhoto(Uri.fromFile(file), deleteAfter = file) else file.delete()
        cameraFile = null
    }
    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(10)) { uris ->
        uris.forEach { vm.addPhoto(it) }
    }
    fun discard() {
        vm.discard()
        onDone(null)
    }
    // A wrong back swipe on the factory floor must not lose what was typed or recorded.
    fun leave() {
        if (vm.hasChanges()) confirmLeave = true else discard()
    }
    BackHandler(onBack = ::leave)
    // A new entry opens at the top (sector, machine); writing a fix goes straight to the fix field.
    LaunchedEffect(Unit) { if (vm.mode == FormMode.FIX && vm.outcome == null) fixFocus.requestFocus() }

    val catalog by Catalogs.current.collectAsStateWithLifecycle()
    val answered = listOf(
        true, d.machine.isNotBlank(), d.type != null || catalog.types.isEmpty(), d.title.isNotBlank(), d.fault.isNotBlank(),
        d.fix.isNotBlank() || d.open, true, d.downtime != null,
    ).count { it }

    Column(Modifier.fillMaxSize().background(Palette.surface).imePadding()) {
        Row(Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(::leave) { Icon(Icon.close, leaveLabel) }
            Text(
                when {
                    vm.outcome == null -> stringResource(vm.mode.title)
                    vm.mode == FormMode.FIX -> stringResource(R.string.form_review_fix)
                    else -> stringResource(R.string.form_review)
                },
                style = MaterialTheme.typography.titleLarge,
            )
        }
        Row(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                if (answered == FIELD_COUNT) stringResource(R.string.form_all_answered) else stringResource(R.string.form_answered, answered, FIELD_COUNT),
                fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
            )
            LinearProgressIndicator(
                { answered / FIELD_COUNT.toFloat() }, Modifier.weight(1f).padding(start = 12.dp).height(6.dp).clip(CircleShape),
                color = Palette.done, trackColor = Palette.surface2, drawStopIndicator = {},
            )
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 24.dp)) {
            vm.outcome?.let { o ->
                Text(
                    if (o.fill == null) stringResource(R.string.form_fill_failed)
                    else stringResource(R.string.form_filled, d.ai.size, "${o.recording.seconds / 60}:%02d".format(o.recording.seconds % 60)),
                    Modifier.fillMaxWidth().padding(bottom = 16.dp).clip(RoundedCornerShape(12.dp)).background(Palette.selected).padding(horizontal = 14.dp, vertical = 12.dp),
                    fontSize = 15.sp, lineHeight = 21.sp,
                )
            }
            Field(stringResource(R.string.field_sector), ai = Fields.SECTOR in d.ai) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    catalog.sectors.forEach { s -> SelectChip(s.label, d.sector.id == s.id, { if (d.sector.id != s.id) vm.setSector(s) }) }
                }
            }
            Field(stringResource(R.string.field_machine), missing = d.machine.isBlank(), ai = Fields.MACHINE in d.ai) {
                val options = (listOf(d.machine).filter { it.isNotBlank() && !d.otherMachine } + machines).distinct().take(5)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    options.forEach { m -> SelectChip(m, !d.otherMachine && d.machine == m, { vm.setMachine(m) }) }
                    SelectChip(stringResource(R.string.form_other_machine), d.otherMachine, { vm.update { it.copy(otherMachine = true, machine = "").touched(Fields.MACHINE) } })
                }
                if (d.otherMachine) TextInput(d.machine, { v -> vm.update { it.copy(machine = v).touched(Fields.MACHINE) } }, stringResource(R.string.form_machine_hint), Modifier.padding(top = 8.dp))
            }
            if (catalog.types.isNotEmpty()) Field(stringResource(R.string.form_type), missing = d.type == null, ai = Fields.TYPE in d.ai) {
                fun pick(t: FaultType) = vm.update { it.copy(type = t).touched(Fields.TYPE) }
                // Up to three fit side by side; longer lists wrap as chips.
                if (catalog.types.size <= 3) Segmented(catalog.types.map { it to it.label }, catalog.types.firstOrNull { it.id == d.type?.id }, ::pick)
                else FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    catalog.types.forEach { t -> SelectChip(t.label, d.type?.id == t.id, { pick(t) }) }
                }
            }
            Field(stringResource(R.string.form_title), missing = d.title.isBlank(), ai = Fields.TITLE in d.ai) {
                TextInput(d.title, { v -> vm.update { it.copy(title = v).touched(Fields.TITLE) } }, stringResource(R.string.form_title_hint), mic = { Dictate(vm, Fields.TITLE) })
            }
            Field(stringResource(R.string.field_fault), missing = d.fault.isBlank(), ai = Fields.FAULT in d.ai, error = if (faultError) stringResource(R.string.form_fault_missing) else null) {
                TextInput(
                    d.fault, { v -> faultError = false; vm.update { it.copy(fault = v).touched(Fields.FAULT) } }, stringResource(R.string.form_fault_hint),
                    Modifier.focusRequester(faultFocus), lines = 2, mic = { Dictate(vm, Fields.FAULT) },
                )
            }
            Field(stringResource(R.string.field_fix), ai = Fields.FIX in d.ai, note = if (d.fix.isBlank()) stringResource(R.string.form_stays_open) else null) {
                TextInput(
                    d.fix, { v -> vm.update { it.copy(fix = v, open = v.isBlank()).touched(Fields.FIX) } },
                    stringResource(R.string.form_fix_hint), Modifier.focusRequester(fixFocus), lines = 2, mic = { Dictate(vm, Fields.FIX) },
                )
            }
            Field(stringResource(R.string.form_photos), note = if (d.photos.isEmpty()) stringResource(R.string.optional) else pluralStringResource(R.plurals.photos_count, d.photos.size, d.photos.size), neutralNote = true) {
                if (d.photos.isNotEmpty()) FlowRow(Modifier.padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    d.photos.forEach { id ->
                        Box(Modifier.size(88.dp)) {
                            val shape = RoundedCornerShape(10.dp)
                            AsyncImage(vm.photos.file(id), stringResource(R.string.photo), Modifier.fillMaxSize().clip(shape).border(1.dp, Palette.outline, shape), contentScale = ContentScale.Crop)
                            Box(
                                Modifier.align(Alignment.TopEnd).padding(4.dp).size(28.dp).clip(CircleShape).background(Color(0xCC1D1E21))
                                    .clickable { vm.removePhoto(id) },
                                contentAlignment = Alignment.Center,
                            ) { Icon(Icon.close, stringResource(R.string.photo_remove), Modifier.size(16.dp), tint = Color.White) }
                        }
                    }
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlineAction(stringResource(R.string.photo_take), Icon.camera, {
                        val file = vm.photos.newCameraFile()
                        cameraFile = file
                        camera.launch(FileProvider.getUriForFile(context, "${context.packageName}.files", file))
                    })
                    OutlineAction(stringResource(R.string.photo_gallery), Icon.image, { gallery.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) })
                }
            }
            Field(stringResource(R.string.field_when), ai = Fields.WHEN in d.ai) {
                val today = LocalDate.now()
                val back = java.time.temporal.ChronoUnit.DAYS.between(d.date, today).toInt()
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    (0..2).forEach { n ->
                        val day = today.minusDays(n.toLong())
                        SelectChip(if (n == 0) stringResource(R.string.today) else if (n == 1) stringResource(R.string.yesterday) else shortDay(day), back == n, { vm.update { it.copy(date = day).touched(Fields.WHEN) } })
                    }
                    SelectChip(if (back in 0..2) stringResource(R.string.form_other_day) else shortDay(d.date), back !in 0..2, { pickDate = true })
                    SelectChip(stringResource(R.string.form_at_time, d.time.toString()), false, { pickTime = true })
                }
                Text(stringResource(R.string.form_date_time, longDate(d.date), d.time.toString()), Modifier.padding(top = 6.dp), fontSize = 14.sp, color = Palette.inkVariant)
            }
            Field(stringResource(R.string.field_downtime), missing = d.downtime == null, ai = Fields.DOWNTIME in d.ai) {
                Downtime(d) { v -> vm.update { it.copy(downtime = v).touched(Fields.DOWNTIME) } }
            }
            Field(stringResource(R.string.field_status)) {
                Segmented(listOf(false to stringResource(R.string.status_solved), true to stringResource(R.string.status_open)), d.open, { o -> vm.update { it.copy(open = o) } })
            }
            Recordings(listOfNotNull(d.recording, d.fixRecording), vm.audio)
            if (vm.mode == FormMode.EDIT) {
                TextButton({ confirmDelete = true }, Modifier.padding(top = 8.dp)) {
                    Icon(Icon.trash, null, Modifier.size(20.dp), tint = Palette.open)
                    Spacer(Modifier.size(8.dp))
                    Text(stringResource(R.string.form_delete), color = Palette.open, fontWeight = FontWeight.SemiBold)
                }
            }
        }
        HorizontalDivider(color = Palette.outline)
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 16.dp), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
            TextButton(::leave) { Text(leaveLabel, fontWeight = FontWeight.SemiBold, color = Palette.primary) }
            Spacer(Modifier.size(8.dp))
            InkButton(stringResource(if (d.open) R.string.form_save_open else R.string.form_save_solved), {
                if (d.fault.isBlank()) {
                    faultError = true
                    faultFocus.requestFocus()
                } else scope.launch { onDone(vm.save()) }
            }, icon = Icon.check)
        }
    }

    if (confirmLeave) AlertDialog(
        { confirmLeave = false },
        title = { Text(stringResource(if (vm.mode == FormMode.NEW) R.string.discard_new_title else R.string.discard_changes_title)) },
        text = { Text(stringResource(if (vm.outcome != null) R.string.discard_with_recording else R.string.discard_text)) },
        confirmButton = { TextButton({ confirmLeave = false; discard() }) { Text(stringResource(R.string.discard), color = Palette.open, fontWeight = FontWeight.SemiBold) } },
        dismissButton = { TextButton({ confirmLeave = false }) { Text(stringResource(R.string.keep_editing), color = Palette.primary) } },
    )
    if (confirmDelete) ConfirmDelete(
        onConfirm = {
            confirmDelete = false
            scope.launch { vm.delete(); onDeleted() }
        },
        onDismiss = { confirmDelete = false },
    )
    if (pickDate) {
        val state = rememberDatePickerState(d.date.atStartOfDay(java.time.ZoneOffset.UTC).toInstant().toEpochMilli())
        DatePickerDialog(
            { pickDate = false },
            confirmButton = {
                TextButton({
                    state.selectedDateMillis?.let { ms -> vm.update { it.copy(date = java.time.Instant.ofEpochMilli(ms).atZone(java.time.ZoneOffset.UTC).toLocalDate()).touched(Fields.WHEN) } }
                    pickDate = false
                }) { Text(stringResource(R.string.choose)) }
            },
            dismissButton = { TextButton({ pickDate = false }) { Text(stringResource(R.string.cancel)) } },
        ) { DatePicker(state) }
    }
    if (pickTime) {
        val state = rememberTimePickerState(d.time.hour, d.time.minute, is24Hour = true)
        AlertDialog(
            { pickTime = false },
            confirmButton = { TextButton({ vm.update { it.copy(time = LocalTime.of(state.hour, state.minute)).touched(Fields.WHEN) }; pickTime = false }) { Text(stringResource(R.string.choose)) } },
            dismissButton = { TextButton({ pickTime = false }) { Text(stringResource(R.string.cancel)) } },
            text = { TimePicker(state) },
        )
    }
}

@Composable
private fun Field(
    label: String,
    missing: Boolean = false,
    ai: Boolean = false,
    note: String? = null,
    neutralNote: Boolean = false,
    error: String? = null,
    content: @Composable () -> Unit,
) {
    Column(Modifier.padding(bottom = 18.dp)) {
        Row(Modifier.fillMaxWidth().padding(bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(label, Modifier.weight(1f), fontSize = 14.sp, fontWeight = FontWeight.Medium, color = Palette.inkVariant)
            when {
                ai -> Text(
                    stringResource(R.string.from_recording), Modifier.clip(RoundedCornerShape(6.dp)).background(Palette.selected).padding(horizontal = 8.dp, vertical = 2.dp),
                    color = Palette.primary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                )
                note != null && neutralNote -> Text(note, fontSize = 14.sp, color = Palette.inkVariant)
                note != null || missing -> Text(
                    note ?: stringResource(R.string.missing), Modifier.clip(RoundedCornerShape(6.dp)).background(Palette.openContainer).padding(horizontal = 8.dp, vertical = 2.dp),
                    color = Palette.open, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                )
            }
        }
        content()
        if (error != null) Text(error, Modifier.padding(top = 4.dp), color = Palette.open, fontSize = 14.sp)
    }
}

@Composable
private fun TextInput(
    value: String,
    onChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    lines: Int = 1,
    mic: (@Composable () -> Unit)? = null,
) {
    OutlinedTextField(
        value, onChange, modifier.fillMaxWidth(),
        placeholder = { Text(placeholder) },
        trailingIcon = mic,
        minLines = lines, singleLine = lines == 1,
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
        shape = RoundedCornerShape(8.dp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedContainerColor = Color.White, unfocusedContainerColor = Color.White,
            unfocusedBorderColor = Palette.fieldOutline, focusedBorderColor = Palette.primary,
        ),
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Downtime(d: Draft, onChange: (Int) -> Unit) {
    val step = { v: Int -> if (v >= 60) 15 else 5 }
    Row(
        Modifier.clip(CircleShape).border(1.dp, Palette.fieldOutline, CircleShape).background(Color.White).padding(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val v = d.downtime
        IconButton({ if (v != null && v > 0) onChange(maxOf(0, v - step(v - 1))) }, enabled = v != null && v > 0) { Icon(Icon.minus, stringResource(R.string.downtime_less)) }
        Text(
            when (v) { null -> "—"; 0 -> "0 min"; else -> formatDowntime(v) },
            Modifier.widthIn(min = 108.dp), fontWeight = FontWeight.SemiBold, fontSize = 17.sp,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        )
        IconButton({ onChange(if (v == null) 5 else v + step(v)) }) { Icon(Icon.plus, stringResource(R.string.downtime_more)) }
    }
    FlowRow(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(0 to stringResource(R.string.downtime_none), 15 to "15 min", 30 to "30 min", 60 to "1 h").forEach { (m, label) ->
            SelectChip(label, d.downtime == m, { onChange(m) })
        }
    }
    val start = d.whenMillis()
    Text(
        when (val v = d.downtime) {
            null -> stringResource(R.string.downtime_pick)
            0 -> stringResource(R.string.downtime_zero)
            else -> stringResource(
                if (localDate(start + v * 60_000L) != localDate(start)) R.string.downtime_span_next_day else R.string.downtime_span,
                hhmm(start), hhmm(start + v * 60_000L),
            )
        },
        Modifier.padding(top = 6.dp), fontSize = 14.sp, color = Palette.inkVariant,
    )
}
