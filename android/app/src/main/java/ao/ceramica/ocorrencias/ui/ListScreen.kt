package ao.ceramica.ocorrencias.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import ao.ceramica.ocorrencias.Graph
import ao.ceramica.ocorrencias.SyncState
import ao.ceramica.ocorrencias.R
import ao.ceramica.ocorrencias.L10n
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import ao.ceramica.ocorrencias.data.Catalogs
import ao.ceramica.ocorrencias.data.EntryRow
import ao.ceramica.ocorrencias.data.FaultType
import ao.ceramica.ocorrencias.data.Sector
import ao.ceramica.ocorrencias.data.Summary
import ao.ceramica.ocorrencias.data.formatDowntime
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.YearMonth

enum class StatusFilter(@androidx.annotation.StringRes val label: Int, val open: Boolean?) {
    ALL(R.string.filter_all, null), OPEN(R.string.filter_open, true), DONE(R.string.filter_solved, false),
}

/** A message for the list; [restoreId] offers "Desfazer" for an entry just deleted. */
data class Notice(val text: String, val restoreId: String? = null)

data class ListFilters(val tab: Sector? = null, val status: StatusFilter = StatusFilter.ALL, val type: FaultType? = null, val query: String = "")

@OptIn(ExperimentalCoroutinesApi::class)
class ListViewModel(private val graph: Graph) : ViewModel() {
    val filters = MutableStateFlow(ListFilters())
    private val started = SharingStarted.WhileSubscribed(5_000)

    /** With the models on the phone the main button records; without them it opens the typed form. */
    val voiceReady = graph.models.ready
    /** Phones with too little memory for the models are not offered voice at all. */
    val voiceOffered get() = graph.models.supported || graph.models.ready.value

    val entries = filters.flatMapLatest { f -> graph.repo.observeEntries(f.tab, f.status.open, f.type, f.query) }
        .stateIn(viewModelScope, started, null)
    val openInTab = filters.flatMapLatest { graph.repo.observeOpen(it.tab) }.stateIn(viewModelScope, started, emptyList())
    val openCounts = graph.repo.observeOpenCounts().stateIn(viewModelScope, started, emptyMap())
    private val shared = graph.edition.sync
    /** Null in the public build: no server, so no sync status. */
    val sync = shared?.state?.stateIn(viewModelScope, started, SyncState(true, false, 0))

    fun update(change: (ListFilters) -> ListFilters) {
        filters.value = change(filters.value)
    }

    fun syncNow() = shared?.requestNow()
    val lastSync get() = shared?.lastSync ?: 0L
    val admin get() = graph.edition.admin
    val people get() = admin && shared != null

    fun restore(id: String) = viewModelScope.launch {
        val author = graph.edition.author.value ?: return@launch
        graph.repo.restore(id, author)
    }

    /** Writes [what] into [dir] (emptied first) and returns the file to share. */
    suspend fun export(dir: java.io.File, what: ExportScope, withPhotos: Boolean): java.io.File = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
        dir.deleteRecursively()
        dir.mkdirs()
        val entries = graph.repo.allEntries().let { all -> what.ids?.let { ids -> all.filter { it.id in ids } } ?: all }
        val zone = java.time.ZoneId.systemDefault()
        val labels = exportLabels()
        if (withPhotos) java.io.File(dir, "${what.fileName}.zip").also { ao.ceramica.ocorrencias.data.Export.zip(it, entries, zone, labels, graph.photos::file) }
        else java.io.File(dir, "${what.fileName}.csv").also { it.writeText(ao.ceramica.ocorrencias.data.Export.csv(entries, zone, labels)) }
    }

    /** Back on the list, nothing is being recorded or reviewed: free the 2 GB the speech models hold. */
    fun releaseSpeech() = viewModelScope.launch { graph.speech.release() }
}

@Composable
fun ListScreen(
    vm: ListViewModel, onOpen: (String) -> Unit, onRecord: (Sector?) -> Unit, onVoice: () -> Unit, onPeople: () -> Unit, onDeletedList: () -> Unit,
    /** The sector and type editor; null where the lists are fixed. */
    onCatalog: (() -> Unit)?,
    /** Save or restore a backup; null where the server keeps the log. */
    onBackup: (() -> Unit)?,
    onAbout: () -> Unit,
    onMachine: (Sector?, String) -> Unit, message: Notice?, onMessageShown: () -> Unit, banner: @Composable () -> Unit,
) {
    LaunchedEffect(Unit) { vm.releaseSpeech() }
    val filters by vm.filters.collectAsStateWithLifecycle()
    val entries by vm.entries.collectAsStateWithLifecycle()
    val openInTab by vm.openInTab.collectAsStateWithLifecycle()
    val counts by vm.openCounts.collectAsStateWithLifecycle()
    val catalog by Catalogs.current.collectAsStateWithLifecycle()
    // The filters follow renames, and drop a sector or type just taken off the lists.
    LaunchedEffect(catalog) {
        vm.update { f ->
            f.copy(
                tab = f.tab?.let { t -> catalog.sectors.firstOrNull { it.id == t.id } },
                type = f.type?.let { t -> catalog.types.firstOrNull { it.id == t.id } },
            )
        }
    }
    val sync = vm.sync?.collectAsStateWithLifecycle()?.value
    val voice by vm.voiceReady.collectAsStateWithLifecycle()
    var searching by remember { mutableStateOf(false) }
    var exporting by remember { mutableStateOf<ExportScope?>(null) }
    val context = androidx.compose.ui.platform.LocalContext.current
    var menu by remember { mutableStateOf(false) }
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    LaunchedEffect(message) {
        if (message != null) {
            val undo = message.restoreId
            val result = snackbar.showSnackbar(
                message.text, actionLabel = if (undo != null) L10n.s(R.string.undo) else null,
                duration = if (undo != null) androidx.compose.material3.SnackbarDuration.Long else androidx.compose.material3.SnackbarDuration.Short,
            )
            if (undo != null && result == androidx.compose.material3.SnackbarResult.ActionPerformed) {
                vm.restore(undo)
                scope.launch { snackbar.showSnackbar(L10n.s(R.string.entry_restored)) }
            }
            // Last: clearing the message restarts this effect.
            onMessageShown()
        }
    }

    Scaffold(
        containerColor = Palette.surface,
        snackbarHost = { SnackbarHost(snackbar) },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { onRecord(filters.tab) },
                containerColor = Palette.primaryContainer, contentColor = Palette.ink,
                shape = RoundedCornerShape(20.dp), modifier = Modifier.height(64.dp),
                icon = { Icon(if (voice) Icon.mic else Icon.plus, null, Modifier.size(28.dp)) },
                text = { Text(stringResource(if (voice) R.string.record_entry else R.string.form_new), fontSize = 17.sp, fontWeight = FontWeight.SemiBold) },
            )
        },
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            Row(Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(start = 14.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Image(painterResource(R.mipmap.ic_launcher), null, Modifier.size(30.dp).clip(RoundedCornerShape(8.dp)))
                Text(stringResource(R.string.list_title), style = androidx.compose.material3.MaterialTheme.typography.titleLarge, modifier = Modifier.padding(start = 10.dp).weight(1f))
                if (sync != null) SyncPill(sync) {
                    vm.syncNow()
                    scope.launch {
                        snackbar.showSnackbar(
                            when {
                                !sync.online && sync.unsent > 0 -> L10n.p(R.plurals.sync_offline_waiting, sync.unsent, sync.unsent)
                                !sync.online -> L10n.s(R.string.sync_offline)
                                vm.lastSync == 0L -> L10n.s(R.string.sync_running)
                                else -> L10n.s(R.string.sync_done, ago(vm.lastSync))
                            }
                        )
                    }
                }
                IconButton({ searching = true }) { Icon(Icon.search, stringResource(R.string.search)) }
                Box {
                    IconButton({ menu = true }) { Icon(Icon.more, stringResource(R.string.more_options)) }
                    DropdownMenu(menu, { menu = false }) {
                        if (vm.people) DropdownMenuItem({ Text(stringResource(R.string.menu_people)) }, { menu = false; onPeople() }, leadingIcon = { Icon(Icon.people, null) })
                        if (vm.admin) DropdownMenuItem({ Text(stringResource(R.string.deleted_title)) }, { menu = false; onDeletedList() }, leadingIcon = { Icon(Icon.trash, null) })
                        if (onCatalog != null) DropdownMenuItem({ Text(stringResource(R.string.catalog_title)) }, { menu = false; onCatalog() }, leadingIcon = { Icon(Icon.pencil, null) })
                        DropdownMenuItem({ Text(stringResource(R.string.menu_export)) }, { menu = false; exporting = ExportScope.all() }, leadingIcon = { Icon(Icon.download, null) })
                        if (onBackup != null) DropdownMenuItem({ Text(stringResource(R.string.backup_title)) }, { menu = false; onBackup() }, leadingIcon = { Icon(Icon.cloud, null) })
                        if (vm.voiceOffered) DropdownMenuItem({ Text(stringResource(R.string.voice_title)) }, { menu = false; onVoice() }, leadingIcon = { Icon(Icon.mic, null) })
                        if (sync != null) DropdownMenuItem({ Text(stringResource(R.string.menu_sync)) }, { menu = false; vm.syncNow() }, leadingIcon = { Icon(Icon.cloud, null) })
                        DropdownMenuItem({ Text(stringResource(R.string.about_title)) }, { menu = false; onAbout() }, leadingIcon = { Icon(Icon.info, null) })
                    }
                }
            }
            banner()
            if (searching) SearchBar(filters.query, { q -> vm.update { it.copy(query = q) } }) {
                searching = false
                vm.update { it.copy(query = "") }
            }
            SectorTabs(catalog.sectors, filters.tab, counts) { t -> vm.update { it.copy(tab = t) } }
            HorizontalDivider(color = Palette.outline)
            Row(
                Modifier.horizontalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically,
            ) {
                StatusFilter.entries.forEach { s -> SelectChip(stringResource(s.label), filters.status == s, { vm.update { it.copy(status = s) } }) }
                if (catalog.types.isNotEmpty()) Box(Modifier.width(1.dp).height(24.dp).background(Palette.outline))
                catalog.types.forEach { t ->
                    SelectChip(t.label, filters.type?.id == t.id, { vm.update { it.copy(type = if (it.type?.id == t.id) null else t) } })
                }
            }
            // A chip chosen off-screen (the row scrolls) must not silently hide entries.
            val shown = listOfNotNull(filters.type?.label, filters.status.takeIf { it != StatusFilter.ALL }?.let { stringResource(it.label) })
            if (shown.isNotEmpty()) {
                Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.filter_only, shown.joinToString(" · ")), Modifier.weight(1f), fontSize = 14.sp, color = Palette.inkVariant)
                    androidx.compose.material3.TextButton({ vm.update { it.copy(status = StatusFilter.ALL, type = null) } }) {
                        Text(stringResource(R.string.filter_show_all), color = Palette.primary, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
            EntryList(entries, openInTab, filters, onOpen, onMachine, onExport = { exporting = it }) { vm.update { it.copy(status = StatusFilter.OPEN) } }
        }
    }
    exporting?.let { what ->
        ExportDialog(what, { exporting = null }) { withPhotos ->
            exporting = null
            scope.launch {
                val file = vm.export(java.io.File(context.cacheDir, "export"), what, withPhotos)
                val uri = androidx.core.content.FileProvider.getUriForFile(context, "${context.packageName}.files", file)
                val send = android.content.Intent(android.content.Intent.ACTION_SEND)
                    .setType(if (withPhotos) "application/zip" else "text/csv")
                    .putExtra(android.content.Intent.EXTRA_STREAM, uri)
                    .putExtra(android.content.Intent.EXTRA_SUBJECT, what.subject)
                    .addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
                // WhatsApp and email show it with the file: the month's summary in words.
                what.text?.let { send.putExtra(android.content.Intent.EXTRA_TEXT, it) }
                context.startActivity(android.content.Intent.createChooser(send, L10n.s(R.string.menu_export)))
            }
        }
    }
}

/** What Exportar writes: the whole logbook, or the entries of one month as the list shows them. */
data class ExportScope(val title: String, val description: String, val fileName: String, val subject: String, val ids: Set<String>?, val text: String?) {
    companion object {
        fun all() = ExportScope(
            L10n.s(R.string.export_all_title), L10n.s(R.string.export_all_text), "${L10n.s(R.string.export_file_prefix)}-${java.time.LocalDate.now()}",
            L10n.s(R.string.app_name), null, null,
        )

        fun month(month: YearMonth, label: String, tab: Sector?, items: List<EntryRow>, summary: Summary): ExportScope {
            // "Novembro" or "Forno, Novembro": what the month export covers.
            val what = tab?.let { "${it.label}, $label" } ?: label
            return ExportScope(
                L10n.s(R.string.export_month_title, label), L10n.p(R.plurals.export_month_text, items.size, items.size, what),
                "${L10n.s(R.string.export_file_prefix)}-$month" + tab?.let { "-${it.id}" }.orEmpty(), "${L10n.s(R.string.app_name)}: $what",
                items.map { it.id }.toSet(), summaryText(what, summary),
            )
        }
    }
}

/** "Novembro: 12 ocorrências, 10 resolvidas, 2 em aberto. Parado 5 h 20 min (Fabricação 3 h, Forno 40 min). Mais avarias: Cortador 3, Feira 2." */
fun summaryText(label: String, s: Summary): String = buildString {
    append(L10n.s(R.string.summary_counts, label, L10n.p(R.plurals.entries_count, s.total, s.total), L10n.p(R.plurals.solved_count, s.done, s.done), s.open))
    if (s.downtime > 0) {
        val bySector = if (s.downtimeBySector.size > 1) {
            " (${s.downtimeBySector.joinToString(", ") { (sec, m) -> "${sec?.label ?: L10n.s(R.string.no_sector)} ${formatDowntime(m)}" }})"
        } else ""
        append(" ").append(L10n.s(R.string.summary_downtime, formatDowntime(s.downtime) + bySector))
    }
    if (s.repeatMachines.isNotEmpty()) append(" ").append(L10n.s(R.string.summary_repeat, s.repeatMachines.joinToString(", ") { "${it.machine} ${it.faults}" }))
}

@Composable
private fun ExportDialog(what: ExportScope, onDismiss: () -> Unit, onExport: (withPhotos: Boolean) -> Unit) {
    androidx.compose.material3.AlertDialog(
        onDismiss,
        title = { Text(what.title) },
        text = { Text(stringResource(R.string.export_dialog_text, what.description)) },
        confirmButton = {
            Column(horizontalAlignment = Alignment.End) {
                androidx.compose.material3.TextButton({ onExport(false) }) { Text(stringResource(R.string.export_table_only), color = Palette.primary, fontWeight = FontWeight.SemiBold) }
                androidx.compose.material3.TextButton({ onExport(true) }) { Text(stringResource(R.string.export_with_photos), color = Palette.primary, fontWeight = FontWeight.SemiBold) }
                androidx.compose.material3.TextButton(onDismiss) { Text(stringResource(R.string.cancel), color = Palette.inkVariant) }
            }
        },
    )
}

@Composable
private fun SyncPill(sync: SyncState, onClick: () -> Unit) {
    val label = when {
        sync.running -> stringResource(R.string.sync_running)
        !sync.online -> stringResource(R.string.sync_no_network) + if (sync.unsent > 0) " · ${sync.unsent}" else ""
        sync.unsent > 0 -> stringResource(R.string.sync_unsent, sync.unsent)
        else -> ""
    }
    val ok = sync.online && sync.unsent == 0
    Row(
        Modifier.height(32.dp).clip(CircleShape).background(if (ok || sync.running) Palette.doneContainer else Palette.surface2)
            .clickable(onClick = onClick).padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val tint = if (ok || sync.running) Palette.done else Palette.inkVariant
        Icon(if (sync.online) Icon.cloud else Icon.cloudOff, if (ok) stringResource(R.string.sync_ok) else label, Modifier.size(18.dp), tint = tint)
        if (label.isNotEmpty()) Text(label, Modifier.padding(start = 6.dp), color = tint, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun SearchBar(query: String, onChange: (String) -> Unit, onClose: () -> Unit) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    TextField(
        query, onChange,
        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp).focusRequester(focus),
        placeholder = { Text(stringResource(R.string.search_hint)) },
        leadingIcon = { Icon(Icon.search, null) },
        trailingIcon = { IconButton(onClose) { Icon(Icon.close, stringResource(R.string.search_close)) } },
        singleLine = true,
        shape = RoundedCornerShape(26.dp),
        colors = TextFieldDefaults.colors(
            focusedContainerColor = Palette.surface2, unfocusedContainerColor = Palette.surface2,
            focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent,
        ),
    )
}

@Composable
private fun SectorTabs(sectors: List<Sector>, selected: Sector?, counts: Map<String?, Int>, onSelect: (Sector?) -> Unit) {
    Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp)) {
        (listOf<Sector?>(null) + sectors).forEach { s ->
            val on = s?.id == selected?.id
            val n = if (s == null) counts.values.sum() else counts[s.id] ?: 0
            Column(Modifier.clickable { onSelect(s) }.padding(horizontal = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Row(Modifier.height(45.dp).padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(s?.label ?: stringResource(R.string.filter_all), color = if (on) Palette.primary else Palette.inkVariant, fontWeight = FontWeight.Medium, fontSize = 15.sp)
                    if (n > 0) Text(
                        "$n", Modifier.padding(start = 6.dp).clip(CircleShape).background(Palette.open).padding(horizontal = 6.dp, vertical = 1.dp),
                        color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                    )
                }
                Box(Modifier.height(3.dp).width(if (on) 40.dp else 0.dp).clip(RoundedCornerShape(topStart = 3.dp, topEnd = 3.dp)).background(Palette.primary))
            }
        }
    }
}

/**
 * The current month by day. Earlier months fold into one row each (Paulo, 2026-11-23) with their
 * resolved and open counts; a tap opens the month with its report (downtime per sector, machines that broke
 * more than once, export). Searching or showing only open entries opens them all.
 */
@Composable
private fun EntryList(
    entries: List<EntryRow>?, open: List<EntryRow>, filters: ListFilters, onOpen: (String) -> Unit,
    onMachine: (Sector?, String) -> Unit, onExport: (ExportScope) -> Unit, onShowOpen: () -> Unit,
) {
    if (entries == null) return
    var expanded by rememberSaveable { mutableStateOf<List<String>>(emptyList()) }
    val thisMonth = YearMonth.now()
    val openAll = filters.query.isNotBlank() || filters.status == StatusFilter.OPEN
    val months = entries.groupBy { yearMonth(it.whenMillis) }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 104.dp)) {
        if (open.isNotEmpty() && filters.status == StatusFilter.ALL && filters.query.isBlank()) {
            item {
                val oldest = open.first()
                OpenBanner(open.size, "${oldest.machine ?: oldest.heading}, ${ago(oldest.whenMillis)}" + if (open.size > 1) " · " + stringResource(R.string.and_more, open.size - 1) else "") {
                    if (open.size == 1) onOpen(oldest.id) else onShowOpen()
                }
            }
        }
        if (entries.isEmpty()) {
            item {
                Text(
                    if (filters.query.isNotBlank()) stringResource(R.string.search_nothing, filters.query) else stringResource(R.string.list_empty),
                    Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 48.dp), textAlign = TextAlign.Center, color = Palette.inkVariant,
                )
            }
        }
        months.forEach { (month, monthItems) ->
            val key = month.toString()
            val folds = month < thisMonth && !openAll
            val summary = if (folds) Summary.of(monthItems) else null
            if (folds) item(key = "month-$key") {
                MonthRow(monthLabel(month), summary!!, key in expanded) { expanded = if (key in expanded) expanded - key else expanded + key }
            }
            if (folds && key !in expanded) return@forEach
            if (folds) item(key = "report-$key") {
                MonthReport(summary!!, showSectors = filters.tab == null, onMachine) {
                    onExport(ExportScope.month(month, monthLabel(month), filters.tab, monthItems, summary))
                }
            }
            monthItems.groupBy { dayLabel(it.whenMillis) }.forEach { (label, items) ->
                item(key = "day-$key-$label") {
                    val minutes = items.sumOf { it.downtime ?: 0 }
                    Row(Modifier.fillMaxWidth().padding(start = 4.dp, end = 4.dp, top = 20.dp, bottom = 8.dp), verticalAlignment = Alignment.Bottom) {
                        Text(label.uppercase(), Modifier.weight(1f).padding(end = 12.dp), fontSize = 13.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.5.sp, color = Palette.inkVariant)
                        Text(
                            countAndDowntime(items.size, minutes),
                            fontSize = 13.sp, color = Palette.inkVariant,
                        )
                    }
                }
                items(items, key = { it.id }) { e ->
                    EntryCard(e, showSector = filters.tab == null, onClick = { onOpen(e.id) })
                    Spacer(Modifier.height(8.dp))
                }
            }
        }
    }
}

/** A past month folded to one row: its name, how many entries and downtime, resolved in green and open in red. */
@Composable
private fun MonthRow(label: String, s: Summary, expanded: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(top = 12.dp).clip(RoundedCornerShape(16.dp)).background(Palette.surface1)
            .border(1.dp, Palette.outline, RoundedCornerShape(16.dp)).clickable(onClick = onClick)
            .padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(label, fontWeight = FontWeight.SemiBold, fontSize = 17.sp)
            Text(
                countAndDowntime(s.total, s.downtime),
                fontSize = 14.sp, color = Palette.inkVariant,
            )
        }
        val done = s.done
        val open = s.open
        if (done > 0) CountBadge(done, Icon.check, Palette.done, Palette.doneContainer, pluralStringResource(R.plurals.solved_count, done, done))
        if (open > 0) CountBadge(open, Icon.clock, Palette.open, Palette.openContainer, stringResource(R.string.open_count, open))
        Icon(
            Icon.chevron, stringResource(if (expanded) R.string.month_close else R.string.month_open),
            Modifier.padding(start = 4.dp).size(24.dp).rotate(if (expanded) 90f else 0f), tint = Palette.inkVariant,
        )
    }
}

/** Under an opened month: where the factory stopped, which machines keep breaking, and the month's export. */
@Composable
private fun MonthReport(s: Summary, showSectors: Boolean, onMachine: (Sector?, String) -> Unit, onExport: () -> Unit) {
    val sectors = showSectors && s.downtimeBySector.isNotEmpty()
    // Nothing stopped and nothing broke twice: only the export, without an empty card around it.
    val framed = sectors || s.repeatMachines.isNotEmpty()
    Column(
        if (!framed) Modifier.fillMaxWidth().padding(top = 4.dp)
        else Modifier.fillMaxWidth().padding(top = 8.dp).clip(RoundedCornerShape(16.dp)).background(Palette.card)
            .border(1.dp, Palette.outline, RoundedCornerShape(16.dp)).padding(start = 16.dp, end = 8.dp, top = 14.dp, bottom = 6.dp),
    ) {
        if (sectors) {
            Overline(stringResource(R.string.report_downtime_by_sector), Modifier.padding(bottom = 4.dp))
            s.downtimeBySector.forEach { (sector, minutes) ->
                Row(Modifier.fillMaxWidth().padding(end = 8.dp, top = 2.dp, bottom = 2.dp)) {
                    Text(sector?.label ?: stringResource(R.string.no_sector), Modifier.weight(1f), fontSize = 15.sp)
                    Text(formatDowntime(minutes), fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                }
            }
            Spacer(Modifier.height(12.dp))
        }
        if (s.repeatMachines.isNotEmpty()) {
            Overline(stringResource(R.string.report_repeat_machines), Modifier.padding(bottom = 2.dp))
            s.repeatMachines.forEach { m ->
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 44.dp).clip(RoundedCornerShape(8.dp)).clickable { onMachine(m.sector, m.machine) },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(m.machine, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                        Text(
                            listOfNotNull(
                                if (showSectors) m.sector?.label else null, pluralStringResource(R.plurals.faults_count, m.faults, m.faults),
                                m.downtime.takeIf { it > 0 }?.let { stringResource(R.string.downtime_stopped, formatDowntime(it)) },
                            )
                                .joinToString(" · "),
                            fontSize = 13.sp, color = Palette.inkVariant,
                        )
                    }
                    Icon(Icon.chevron, stringResource(R.string.see_history), Modifier.size(20.dp), tint = Palette.inkVariant)
                }
            }
            Spacer(Modifier.height(4.dp))
        }
        androidx.compose.material3.TextButton(onExport, Modifier.align(Alignment.End)) {
            Icon(Icon.download, null, Modifier.size(18.dp), tint = Palette.primary)
            Text(stringResource(R.string.export_month), Modifier.padding(start = 6.dp), color = Palette.primary, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
private fun CountBadge(n: Int, icon: ImageVector, fg: Color, bg: Color, description: String) {
    Row(
        Modifier.padding(start = 6.dp).height(30.dp).clip(CircleShape).background(bg).padding(start = 7.dp, end = 10.dp)
            .clearAndSetSemantics { contentDescription = description },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, Modifier.size(16.dp), tint = fg)
        Text("$n", Modifier.padding(start = 4.dp), color = fg, fontSize = 15.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun OpenBanner(count: Int, detail: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(top = 12.dp).clip(RoundedCornerShape(16.dp)).background(Palette.openContainer)
            .border(1.dp, Palette.openBorder, RoundedCornerShape(16.dp)).clickable(onClick = onClick)
            .padding(start = 12.dp, end = 8.dp, top = 12.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(36.dp).clip(CircleShape).background(Palette.open), contentAlignment = Alignment.Center) {
            Text("$count", color = Color.White, fontWeight = FontWeight.Bold)
        }
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(pluralStringResource(R.plurals.open_banner, count), fontWeight = FontWeight.SemiBold)
            Text(detail, fontSize = 14.sp, color = Palette.inkVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Icon(Icon.chevron, null, tint = Palette.open)
    }
}

/** An entry on a list; [whenText] is the time under a day heading, the date where there is none. */
@Composable
fun EntryCard(e: EntryRow, showSector: Boolean, whenText: String = hhmm(e.whenMillis), title: String = e.machine ?: e.heading, onClick: () -> Unit) {
    val meta = listOfNotNull(
        if (showSector) Sector.of(e.sector)?.label ?: stringResource(R.string.no_sector) else null,
        whenText,
        FaultType.of(e.type)?.label,
        e.downtime?.takeIf { it > 0 }?.let { stringResource(R.string.downtime_stopped, formatDowntime(it)) },
        e.photoCount.takeIf { it > 0 }?.let { pluralStringResource(R.plurals.photos_count, it, it) },
    ).joinToString(" · ")
    Surface(
        onClick, Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp), color = Palette.card,
        border = BorderStroke(1.dp, Palette.outline),
    ) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
            Row(verticalAlignment = Alignment.Top) {
                Column(Modifier.weight(1f).padding(end = 8.dp)) {
                    Text(title, fontWeight = FontWeight.SemiBold, fontSize = 17.sp)
                    Text(meta, fontSize = 14.sp, color = Palette.inkVariant)
                }
                StatusChip(e.open, e.whenMillis)
            }
            Spacer(Modifier.height(10.dp))
            CardLine(stringResource(R.string.field_fault), e.fault ?: e.title ?: "", none = false)
            Spacer(Modifier.height(4.dp))
            CardLine(stringResource(R.string.field_fix), e.fix ?: stringResource(R.string.not_solved), none = e.fix == null)
        }
    }
}

@Composable
private fun CardLine(label: String, text: String, none: Boolean) {
    Row {
        Overline(label, Modifier.width(72.dp).padding(top = 2.dp))
        Text(
            text, fontSize = 15.sp, lineHeight = 21.sp, maxLines = 2, overflow = TextOverflow.Ellipsis,
            color = if (none) Palette.open else Palette.ink,
            fontStyle = if (none) androidx.compose.ui.text.font.FontStyle.Italic else null,
        )
    }
}

/** "3 registos · parado 1 h 20 min" under a day or a month. */
@Composable
private fun countAndDowntime(count: Int, minutes: Int) = pluralStringResource(R.plurals.records_count, count, count) +
    if (minutes > 0) " · " + stringResource(R.string.downtime_stopped, formatDowntime(minutes)) else ""
