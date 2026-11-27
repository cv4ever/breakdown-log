package ao.ceramica.ocorrencias

import android.app.Application
import android.content.Context
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.text.font.FontWeight
import ao.ceramica.ocorrencias.data.Catalog
import ao.ceramica.ocorrencias.data.CatalogStore
import ao.ceramica.ocorrencias.data.Catalogs
import ao.ceramica.ocorrencias.data.Templates
import ao.ceramica.ocorrencias.ui.InkButton
import ao.ceramica.ocorrencias.ui.Palette
import androidx.compose.ui.res.stringResource
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import ao.ceramica.ocorrencias.data.BackupFile
import ao.ceramica.ocorrencias.data.Backups
import ao.ceramica.ocorrencias.ui.RestoreAction

fun createEdition(app: Application, graph: Graph): Edition = PublicEdition(app, graph.backups)

/**
 * The log lives on this phone only: no server, no accounts. First open asks the person's name, which signs their
 * edits, then a template for the sectors and types, which they can edit later; or restores a backup instead.
 */
class PublicEdition(app: Application, private val backups: Backups) : Edition {
    private val prefs = app.getSharedPreferences("owner", Context.MODE_PRIVATE)
    private val name = MutableStateFlow(prefs.getString(NAME, null))

    override val author: StateFlow<String?> = name.asStateFlow()
    override val admin: Boolean get() = true
    override val sync: Sync? get() = null
    override val catalogStore = CatalogStore(app)
    override val playUpdates: PlayUpdates? get() = null

    /** A restored backup brings its lists (merged with any already here) and, on a new phone, the person's name. */
    override val applyBackup: (BackupFile) -> Unit = { file ->
        file.catalog?.let { catalogStore.save(Catalogs.current.value.mergedWith(it)) }
        file.owner?.takeIf { name.value == null }?.let(::save)
    }

    private fun save(value: String) {
        prefs.edit().putString(NAME, value).apply()
        name.value = value
    }

    @Composable
    override fun Gate(content: @Composable () -> Unit) {
        val current by author.collectAsStateWithLifecycle()
        val catalog by Catalogs.current.collectAsStateWithLifecycle()
        when {
            current == null -> NameScreen(::save) { RestoreAction(backups, applyBackup) }
            catalog.sectors.isEmpty() -> TemplateScreen(catalogStore::save)
            else -> content()
        }
    }

    private companion object {
        const val NAME = "name"
    }
}

/** First open: the name that goes into each entry's history and the export, or a backup from another phone. */
@Composable
private fun NameScreen(onDone: (String) -> Unit, restore: @Composable () -> Unit) {
    var name by remember { mutableStateOf("") }
    Column(
        Modifier.fillMaxSize().background(Palette.surface).imePadding().padding(24.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        Image(painterResource(R.mipmap.ic_launcher), null, Modifier.size(64.dp).clip(RoundedCornerShape(16.dp)))
        Text(stringResource(R.string.app_name), style = MaterialTheme.typography.headlineSmall, modifier = Modifier.padding(top = 20.dp))
        Text(
            stringResource(R.string.start_name_text),
            Modifier.padding(top = 8.dp, bottom = 20.dp), color = Palette.inkVariant, fontSize = 16.sp,
        )
        OutlinedTextField(
            name, { name = it.take(40) }, Modifier.fillMaxWidth(),
            label = { Text(stringResource(R.string.start_name)) }, singleLine = true,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
        )
        InkButton(stringResource(R.string.start_continue), { onDone(name.trim()) }, Modifier.fillMaxWidth().padding(top = 8.dp), enabled = name.isNotBlank())
        Text(stringResource(R.string.start_restore_hint), Modifier.padding(top = 24.dp), color = Palette.inkVariant, fontSize = 14.sp)
        restore()
    }
}

/** Second step of first open: the starting sectors and types. */
@Composable
private fun TemplateScreen(onPick: (Catalog) -> Unit) {
    Column(Modifier.fillMaxSize().background(Palette.surface).verticalScroll(rememberScrollState()).padding(24.dp)) {
        Text(stringResource(R.string.start_template_title), style = MaterialTheme.typography.headlineSmall, modifier = Modifier.padding(top = 24.dp))
        Text(
            stringResource(R.string.start_template_text),
            Modifier.padding(top = 8.dp, bottom = 16.dp), color = Palette.inkVariant, fontSize = 16.sp,
        )
        Templates.all(stringResource(R.string.language)).forEach { t ->
            val shape = RoundedCornerShape(12.dp)
            Column(
                Modifier.fillMaxWidth().padding(bottom = 10.dp).clip(shape).border(1.dp, Palette.outline, shape)
                    .background(Palette.surface1).clickable { onPick(t) }.padding(horizontal = 16.dp, vertical = 14.dp),
            ) {
                Text(t.name, fontWeight = FontWeight.SemiBold, fontSize = 17.sp)
                Text(t.sectors.joinToString(" · ") { it.label }, Modifier.padding(top = 4.dp), color = Palette.inkVariant, fontSize = 14.sp)
                if (t.types.isNotEmpty()) {
                    Text(stringResource(R.string.start_template_types, t.types.joinToString(", ") { it.label }), color = Palette.inkVariant, fontSize = 14.sp)
                }
            }
        }
    }
}
