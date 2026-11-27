package ao.ceramica.ocorrencias.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import ao.ceramica.ocorrencias.Graph
import ao.ceramica.ocorrencias.L10n
import ao.ceramica.ocorrencias.R
import androidx.compose.ui.res.stringResource
import ao.ceramica.ocorrencias.data.Entry
import ao.ceramica.ocorrencias.data.EventKind
import ao.ceramica.ocorrencias.data.TimelineEvent
import ao.ceramica.ocorrencias.data.formatDowntime
import coil3.compose.AsyncImage
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class DetailViewModel(private val graph: Graph, private val id: String) : ViewModel() {
    val entry = graph.repo.observeEntry(id).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val localPhotos = graph.repo.observeLocalPhotos().map { it.toSet() }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptySet())
    val photos = graph.photos
    val audio = graph.audio

    /** Only a shared log has edits waiting to be sent. */
    val shared = graph.edition.sync != null

    /** Recording the fix needs the voice models; without them the fix is written. */
    val voiceReady = graph.models.ready

    /** Set when this phone deleted the entry, so the list offers to undo it. */
    var deletedHere = false
        private set

    fun delete() = viewModelScope.launch {
        val author = graph.edition.author.value ?: return@launch
        deletedHere = true
        graph.repo.delete(id, author)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DetailScreen(
    vm: DetailViewModel, onBack: () -> Unit, onEdit: () -> Unit, onRecordFix: () -> Unit, onWriteFix: () -> Unit,
    onMachine: (String) -> Unit, onDeleted: (undoable: Boolean) -> Unit,
) {
    val data by vm.entry.collectAsStateWithLifecycle()
    val local by vm.localPhotos.collectAsStateWithLifecycle()
    var viewing by remember { mutableStateOf<String?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }
    val e = data?.entry
    // Deleted here or on another phone: leave for the list.
    LaunchedEffect(e?.deleted) { if (e?.deleted == true) onDeleted(vm.deletedHere) }
    Column(Modifier.fillMaxSize().background(Palette.surface)) {
        Row(Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onBack) { Icon(Icon.back, stringResource(R.string.back)) }
            Text(stringResource(R.string.detail_title), style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
            if (e != null) {
                IconButton({ confirmDelete = true }) { Icon(Icon.trash, stringResource(R.string.delete)) }
                IconButton(onEdit) { Icon(Icon.pencil, stringResource(R.string.edit)) }
            }
        }
        if (e == null) return@Column
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 24.dp)) {
            StatusChip(e.open, e.whenMillis)
            Text(e.heading, style = MaterialTheme.typography.headlineSmall, modifier = Modifier.padding(top = 6.dp, bottom = 8.dp))
            MetaBox(e, vm.shared)
            e.machine?.let { machine ->
                Row(
                    Modifier.fillMaxWidth().padding(bottom = 16.dp).clip(RoundedCornerShape(12.dp)).border(1.dp, Palette.outline, RoundedCornerShape(12.dp))
                        .clickable { onMachine(machine) }.padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(stringResource(R.string.detail_machine_history, machine), Modifier.weight(1f), color = Palette.primary, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                    Icon(Icon.chevron, null, tint = Palette.primary)
                }
            }
            Block(stringResource(R.string.field_fault)) { Text(e.fault ?: "", fontSize = 17.sp, lineHeight = 25.sp) }
            Block(stringResource(R.string.field_fix)) {
                if (e.fix != null) Text(e.fix, fontSize = 17.sp, lineHeight = 25.sp)
                else Text(stringResource(R.string.detail_no_fix), fontSize = 17.sp, color = Palette.open, fontStyle = FontStyle.Italic)
            }
            if (e.photos.isNotEmpty()) Block("${stringResource(R.string.form_photos)} · ${e.photos.size}") {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    e.photos.forEach { id ->
                        val shape = RoundedCornerShape(10.dp)
                        Box(
                            Modifier.size(88.dp).clip(shape).border(1.dp, Palette.outline, shape).background(Palette.surface1)
                                .clickable(enabled = id in local) { viewing = id },
                            contentAlignment = Alignment.Center,
                        ) {
                            if (id in local) AsyncImage(vm.photos.file(id), stringResource(R.string.photo), Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                            else Text(stringResource(R.string.detail_photo_pending), fontSize = 11.sp, textAlign = TextAlign.Center, color = Palette.inkVariant, modifier = Modifier.padding(6.dp))
                        }
                    }
                }
            }
            Block(stringResource(R.string.detail_timeline)) { Timeline(data!!.timeline, e) }
            Recordings(listOfNotNull(e.recording, e.fixRecording), vm.audio)
        }
        if (e.open) {
            HorizontalDivider(color = Palette.outline)
            Column(Modifier.fillMaxWidth().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                val voice by vm.voiceReady.collectAsStateWithLifecycle()
                if (voice) {
                    Text(stringResource(R.string.detail_record_fix_hint), Modifier.padding(bottom = 8.dp), fontSize = 14.sp, color = Palette.inkVariant)
                    InkButton(stringResource(R.string.detail_record_fix), onRecordFix, Modifier.fillMaxWidth(), icon = Icon.mic)
                    TextButton(onWriteFix) { Text(stringResource(R.string.form_fix), color = Palette.primary, fontWeight = FontWeight.SemiBold) }
                } else InkButton(stringResource(R.string.form_fix), onWriteFix, Modifier.fillMaxWidth(), icon = Icon.pencil)
            }
        }
    }
    viewing?.let { id ->
        Dialog({ viewing = null }, DialogProperties(usePlatformDefaultWidth = false)) {
            Box(Modifier.fillMaxSize().background(Color.Black).clickable { viewing = null }) {
                AsyncImage(vm.photos.file(id), stringResource(R.string.photo), Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
            }
        }
    }
    if (confirmDelete) ConfirmDelete(
        onConfirm = {
            confirmDelete = false
            vm.delete()
        },
        onDismiss = { confirmDelete = false },
    )
}

@Composable
private fun MetaBox(e: Entry, shared: Boolean) {
    val stop = when (val d = e.downtime) {
        null -> stringResource(R.string.not_given)
        0 -> stringResource(R.string.downtime_none)
        else -> stringResource(R.string.detail_downtime, formatDowntime(d), hhmm(e.whenMillis), hhmm(e.whenMillis + d * 60_000L))
    }
    val rows = listOf(
        stringResource(R.string.field_sector) to (e.sector?.label ?: stringResource(R.string.no_sector)),
        stringResource(R.string.field_machine) to (e.machine ?: stringResource(R.string.not_given)),
        stringResource(R.string.field_type) to (e.type?.label ?: stringResource(R.string.not_given)),
        stringResource(R.string.field_when) to "${longDate(e.whenMillis)}, ${hhmm(e.whenMillis)} (${ago(e.whenMillis)})",
        stringResource(R.string.field_downtime) to stop,
        stringResource(R.string.col_created_by) to e.createdBy +
            if (e.editors.isNotEmpty()) ", " + stringResource(R.string.detail_edited_by, e.editors.joinToString(", ")) else "",
    )
    Column(
        Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 20.dp).clip(RoundedCornerShape(12.dp)).background(Palette.surface1)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        rows.forEach { (k, v) ->
            Row {
                Text(k, Modifier.width(112.dp), color = Palette.inkVariant, fontSize = 15.sp)
                Text(v, fontWeight = FontWeight.Medium, fontSize = 15.sp)
            }
        }
        if (shared && e.pending) Text(stringResource(R.string.detail_pending), fontSize = 13.sp, color = Palette.inkVariant)
    }
}

@Composable
private fun Block(title: String, content: @Composable () -> Unit) {
    Column(Modifier.padding(bottom = 18.dp)) {
        Overline(title, Modifier.padding(bottom = 4.dp))
        content()
    }
}

@Composable
private fun Timeline(events: List<TimelineEvent>, e: Entry) {
    val rows = events.map { Triple(stamp(it.at), it.text(), dotColor(it.kind)) } +
        if (e.open) listOf(Triple(stringResource(R.string.now), stringResource(R.string.status_open_since, ago(e.whenMillis)), Palette.open)) else emptyList()
    Column {
        rows.forEachIndexed { i, (time, text, color) ->
            Row(Modifier.height(IntrinsicSize.Min)) {
                Column(Modifier.width(24.dp).fillMaxHeight(), horizontalAlignment = Alignment.Start) {
                    Box(Modifier.padding(top = 5.dp).size(11.dp).clip(CircleShape).background(color))
                    if (i < rows.lastIndex) Box(Modifier.padding(start = 5.dp, top = 4.dp, bottom = 2.dp).width(1.dp).weight(1f).background(Palette.outline))
                }
                Text(
                    androidx.compose.ui.text.buildAnnotatedString {
                        pushStyle(androidx.compose.ui.text.SpanStyle(fontWeight = FontWeight.SemiBold)); append(time); pop()
                        append("  "); append(text)
                    },
                    fontSize = 15.sp, lineHeight = 21.sp, modifier = Modifier.padding(bottom = 14.dp),
                )
            }
        }
    }
    Spacer(Modifier.height(4.dp))
}

private fun dotColor(kind: EventKind) = when (kind) {
    EventKind.FAULT -> Palette.open
    EventKind.SOLVED -> Palette.done
    EventKind.EDIT, EventKind.DELETED, EventKind.RESTORED -> Palette.primary
    EventKind.BACK -> Palette.inkVariant
}

/** A timeline line in the app's language. */
private fun TimelineEvent.text(): String = when (kind) {
    EventKind.FAULT -> L10n.s(R.string.tl_fault, heading ?: L10n.s(R.string.no_machine), author.orEmpty())
    EventKind.BACK -> L10n.s(R.string.tl_back, formatDowntime(minutes))
    EventKind.SOLVED -> author?.let { L10n.s(R.string.tl_solved_by, it) } ?: L10n.s(R.string.tl_solved)
    EventKind.EDIT -> L10n.s(R.string.tl_edited, author.orEmpty(), fields.joinToString(", ") { fieldLabel(it) })
    EventKind.DELETED -> L10n.s(R.string.tl_deleted, author.orEmpty())
    EventKind.RESTORED -> L10n.s(R.string.tl_restored, author.orEmpty())
}
