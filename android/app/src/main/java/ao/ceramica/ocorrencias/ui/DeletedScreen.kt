package ao.ceramica.ocorrencias.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import ao.ceramica.ocorrencias.Graph
import ao.ceramica.ocorrencias.R
import androidx.compose.ui.res.stringResource
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class DeletedViewModel(private val graph: Graph) : ViewModel() {
    val entries = graph.repo.observeDeleted().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun restore(id: String) = viewModelScope.launch {
        val author = graph.edition.author.value ?: return@launch
        graph.repo.restore(id, author)
    }
}

/** Admins: entries anyone deleted, with who and when, to put back a mistake. */
@Composable
fun DeletedScreen(vm: DeletedViewModel, onBack: () -> Unit) {
    val entries by vm.entries.collectAsStateWithLifecycle()
    Column(Modifier.fillMaxSize().background(Palette.surface)) {
        Row(Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onBack) { Icon(Icon.back, stringResource(R.string.back)) }
            Text(stringResource(R.string.deleted_title), style = MaterialTheme.typography.titleLarge)
        }
        val list = entries ?: return@Column
        if (list.isEmpty()) {
            Text(
                stringResource(R.string.deleted_none), Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 48.dp),
                textAlign = TextAlign.Center, color = Palette.inkVariant,
            )
            return@Column
        }
        LazyColumn(Modifier.fillMaxSize()) {
            items(list, key = { it.id }) { e ->
                val deletion = e.deletion!!
                Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 10.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(e.heading, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        e.fault?.let { Text(it, fontSize = 14.sp, maxLines = 2, overflow = TextOverflow.Ellipsis) }
                        Text(
                            stringResource(R.string.deleted_line, e.sector?.label ?: stringResource(R.string.no_sector), dayLabel(e.whenMillis), deletion.by, ago(deletion.at)),
                            fontSize = 13.sp, color = Palette.inkVariant,
                        )
                    }
                    TextButton({ vm.restore(e.id) }) { Text(stringResource(R.string.restore), color = Palette.primary, fontWeight = FontWeight.SemiBold) }
                }
                HorizontalDivider(color = Palette.outline)
            }
        }
    }
}
