package ao.ceramica.ocorrencias.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ao.ceramica.ocorrencias.data.Catalog
import ao.ceramica.ocorrencias.data.CatalogStore
import ao.ceramica.ocorrencias.data.Catalogs
import ao.ceramica.ocorrencias.R
import androidx.compose.ui.res.stringResource

/** Which list a dialog changes, with its "new" dialog title and the note before removing. */
private enum class ListKind(val newTitle: Int, val removeNote: Int) {
    SECTOR(R.string.catalog_new_sector, R.string.catalog_remove_sector_note),
    TYPE(R.string.catalog_new_type, R.string.catalog_remove_type_note),
}

/** A name being added ([id] null) or renamed. */
private data class Naming(val kind: ListKind, val id: String?, val label: String)

private data class Removing(val kind: ListKind, val id: String, val label: String)

/** Public build: the person's own sectors and fault types. Every change is saved at once. */
@Composable
fun CatalogScreen(store: CatalogStore, onBack: () -> Unit) {
    val catalog by Catalogs.current.collectAsStateWithLifecycle()
    var naming by remember { mutableStateOf<Naming?>(null) }
    var removing by remember { mutableStateOf<Removing?>(null) }
    fun save(change: (Catalog) -> Catalog) = store.save(change(Catalogs.current.value))

    Column(Modifier.fillMaxSize().background(Palette.surface)) {
        Row(Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onBack) { Icon(Icon.back, stringResource(R.string.back)) }
            Text(stringResource(R.string.catalog_title), style = MaterialTheme.typography.titleLarge)
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 24.dp)) {
            Section(
                stringResource(R.string.catalog_sectors), stringResource(R.string.catalog_sectors_hint),
                catalog.sectors.map { it.id to it.label }, canRemove = catalog.sectors.size > 1,
                onAdd = { naming = Naming(ListKind.SECTOR, null, "") },
                onRename = { id, label -> naming = Naming(ListKind.SECTOR, id, label) },
                onRemove = { id, label -> removing = Removing(ListKind.SECTOR, id, label) },
                onUp = { id -> save { it.moveSectorUp(id) } },
            )
            Section(
                stringResource(R.string.form_type), stringResource(R.string.catalog_types_hint),
                catalog.types.map { it.id to it.label }, canRemove = true,
                onAdd = { naming = Naming(ListKind.TYPE, null, "") },
                onRename = { id, label -> naming = Naming(ListKind.TYPE, id, label) },
                onRemove = { id, label -> removing = Removing(ListKind.TYPE, id, label) },
                onUp = { id -> save { it.moveTypeUp(id) } },
            )
        }
    }

    naming?.let { n ->
        var text by remember(n) { mutableStateOf(n.label) }
        val taken = when (n.kind) {
            ListKind.SECTOR -> catalog.sectors.filter { it.id != n.id }.map { it.label }
            ListKind.TYPE -> catalog.types.filter { it.id != n.id }.map { it.label }
        }.any { it.equals(text.trim(), ignoreCase = true) }
        AlertDialog(
            { naming = null },
            title = { Text(stringResource(if (n.id == null) n.kind.newTitle else R.string.catalog_rename)) },
            text = {
                Column {
                    OutlinedTextField(
                        text, { text = it.take(40) }, label = { Text(stringResource(R.string.catalog_name)) }, singleLine = true, isError = taken,
                        supportingText = {
                            Text(if (taken) stringResource(R.string.catalog_taken) else if (n.id != null) stringResource(R.string.catalog_rename_note) else "")
                        },
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                    )
                }
            },
            confirmButton = {
                TextButton({
                    save { c ->
                        when {
                            n.kind == ListKind.SECTOR && n.id == null -> c.addSector(text)
                            n.kind == ListKind.SECTOR -> c.renameSector(n.id!!, text)
                            n.id == null -> c.addType(text)
                            else -> c.renameType(n.id!!, text)
                        }
                    }
                    naming = null
                }, enabled = text.isNotBlank() && !taken) { Text(stringResource(R.string.save), color = Palette.primary, fontWeight = FontWeight.SemiBold) }
            },
            dismissButton = { TextButton({ naming = null }) { Text(stringResource(R.string.cancel), color = Palette.inkVariant) } },
        )
    }

    removing?.let { r ->
        AlertDialog(
            { removing = null },
            title = { Text(stringResource(R.string.catalog_remove_title, r.label)) },
            text = { Text(stringResource(r.kind.removeNote)) },
            confirmButton = {
                TextButton({
                    save { if (r.kind == ListKind.SECTOR) it.removeSector(r.id) else it.removeType(r.id) }
                    removing = null
                }) { Text(stringResource(R.string.catalog_remove), color = Palette.open, fontWeight = FontWeight.SemiBold) }
            },
            dismissButton = { TextButton({ removing = null }) { Text(stringResource(R.string.cancel), color = Palette.primary) } },
        )
    }
}

@Composable
private fun Section(
    title: String, hint: String, items: List<Pair<String, String>>, canRemove: Boolean,
    onAdd: () -> Unit, onRename: (String, String) -> Unit, onRemove: (String, String) -> Unit, onUp: (String) -> Unit,
) {
    Overline(title, Modifier.padding(top = 20.dp))
    Text(hint, Modifier.padding(top = 4.dp, bottom = 8.dp), color = Palette.inkVariant, fontSize = 14.sp)
    items.forEachIndexed { i, (id, label) ->
        Row(Modifier.fillMaxWidth().heightIn(min = 52.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(label, Modifier.weight(1f), fontSize = 16.sp)
            if (i > 0) IconButton({ onUp(id) }) { Icon(Icon.chevron, stringResource(R.string.catalog_move_up, label), Modifier.rotate(-90f)) }
            IconButton({ onRename(id, label) }) { Icon(Icon.pencil, stringResource(R.string.catalog_rename_item, label)) }
            if (canRemove) IconButton({ onRemove(id, label) }) { Icon(Icon.trash, stringResource(R.string.catalog_remove_item, label)) }
        }
        HorizontalDivider(color = Palette.outline)
    }
    OutlineAction(stringResource(R.string.catalog_add), Icon.plus, onAdd, Modifier.padding(top = 12.dp))
}
