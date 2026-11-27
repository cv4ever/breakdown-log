package ao.ceramica.ocorrencias.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ao.ceramica.ocorrencias.Graph
import ao.ceramica.ocorrencias.L10n
import ao.ceramica.ocorrencias.R
import ao.ceramica.ocorrencias.data.BackupFile
import ao.ceramica.ocorrencias.data.BackupFormatException
import ao.ceramica.ocorrencias.data.Backups
import kotlinx.coroutines.launch
import java.io.IOException
import java.time.LocalDate

/** Public build: save the whole log to a file the person keeps elsewhere, or bring one back. */
@Composable
fun BackupScreen(graph: Graph, apply: (BackupFile) -> Unit, onBack: () -> Unit) {
    val scope = rememberCoroutineScope()
    val last by graph.backups.lastSaved.collectAsStateWithLifecycle()
    var busy by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<String?>(null) }
    val create = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        busy = true
        scope.launch {
            result = try {
                val saved = graph.backups.save(uri, graph.edition.author.value)
                L10n.p(R.plurals.backup_saved, saved.entries, saved.entries, saved.photos)
            } catch (e: IOException) {
                L10n.s(R.string.backup_save_failed, e.message.orEmpty())
            }
            busy = false
        }
    }
    Column(Modifier.fillMaxSize().background(Palette.surface)) {
        Row(Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onBack) { Icon(Icon.back, stringResource(R.string.back)) }
            Text(stringResource(R.string.backup_title), style = MaterialTheme.typography.titleLarge)
        }
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(stringResource(R.string.backup_intro), fontSize = 16.sp, lineHeight = 23.sp)
            Text(
                if (last == 0L) stringResource(R.string.backup_never) else stringResource(R.string.backup_last, ago(last)),
                color = if (last == 0L) Palette.open else Palette.inkVariant, fontWeight = FontWeight.SemiBold,
            )
            InkButton(
                stringResource(R.string.backup_save), { create.launch("${L10n.s(R.string.export_file_prefix)}-backup-${LocalDate.now()}.zip") },
                Modifier.fillMaxWidth(), icon = Icon.download, enabled = !busy,
            )
            RestoreAction(graph.backups, apply, enabled = !busy) { busy = it; if (it) result = null }
            result?.let { Text(it, color = Palette.inkVariant) }
            Text(stringResource(R.string.backup_android_note), fontSize = 14.sp, lineHeight = 20.sp, color = Palette.inkVariant)
        }
    }
}

/**
 * "Restore a backup": picks the file, restores it and tells what came back. Also on the first-open screen of the
 * public build, so a new phone starts from the old one's log.
 */
@Composable
fun RestoreAction(backups: Backups, apply: (BackupFile) -> Unit, enabled: Boolean = true, onBusy: (Boolean) -> Unit = {}) {
    val scope = rememberCoroutineScope()
    var message by remember { mutableStateOf<String?>(null) }
    val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        onBusy(true)
        scope.launch {
            message = try {
                val restored = backups.restore(uri, apply)
                if (restored.entries == 0) L10n.s(R.string.backup_nothing_new)
                else L10n.p(R.plurals.backup_restored, restored.entries, restored.entries)
            } catch (e: BackupFormatException) {
                L10n.s(R.string.backup_not_a_backup)
            } catch (e: IOException) {
                L10n.s(R.string.backup_restore_failed, e.message.orEmpty())
            }
            onBusy(false)
        }
    }
    Column {
        TextButton({ open.launch(arrayOf("application/zip", "application/octet-stream")) }, enabled = enabled) {
            Icon(Icon.download, null, tint = Palette.primary)
            Text(stringResource(R.string.backup_restore), Modifier.padding(start = 8.dp), color = Palette.primary, fontWeight = FontWeight.SemiBold)
        }
        message?.let { Text(it, color = Palette.inkVariant) }
    }
}
