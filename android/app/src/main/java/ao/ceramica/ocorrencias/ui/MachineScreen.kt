package ao.ceramica.ocorrencias.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import ao.ceramica.ocorrencias.Graph
import ao.ceramica.ocorrencias.R
import androidx.compose.ui.res.stringResource
import ao.ceramica.ocorrencias.data.Catalogs
import ao.ceramica.ocorrencias.data.MachineKey
import ao.ceramica.ocorrencias.data.Sector
import ao.ceramica.ocorrencias.data.Summary
import ao.ceramica.ocorrencias.data.formatDowntime
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

/** Every fault of one machine, newest first: the same name in the same sector, whatever its case or accents. */
class MachineViewModel(graph: Graph, val sector: Sector?, val machine: String) : ViewModel() {
    private val key = MachineKey.of(sector?.id, machine)
    val entries = graph.repo.observeEntries(sector, null, null, "")
        .map { list -> list.filter { MachineKey.of(it) == key } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
}

@Composable
fun MachineScreen(vm: MachineViewModel, onBack: () -> Unit, onOpen: (String) -> Unit) {
    val entries by vm.entries.collectAsStateWithLifecycle()
    Column(Modifier.fillMaxSize().background(Palette.surface)) {
        Row(Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onBack) { Icon(Icon.back, stringResource(R.string.back)) }
            Column(Modifier.weight(1f)) {
                Text(entries?.firstOrNull()?.machine ?: vm.machine, style = MaterialTheme.typography.titleLarge)
                Text(stringResource(R.string.machine_history) + (vm.sector?.let { " · ${it.label}" } ?: ""), fontSize = 14.sp, color = Palette.inkVariant)
            }
        }
        val list = entries ?: return@Column
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 24.dp)) {
            item { MachineTotals(list) }
            items(list, key = { it.id }) { e ->
                // The machine is the screen's title: each card names what happened instead.
                EntryCard(e, showSector = false, whenText = shortDate(e.whenMillis), title = e.heading, onClick = { onOpen(e.id) })
                Spacer(Modifier.height(8.dp))
            }
        }
    }
}

@Composable
private fun MachineTotals(list: List<ao.ceramica.ocorrencias.data.EntryRow>) {
    if (list.isEmpty()) return
    val s = Summary.of(list)
    val types = Catalogs.current.value.allTypes.map { t -> t to list.count { it.type == t.id } }.filter { it.second > 0 }
    val rows = listOfNotNull(
        stringResource(R.string.machine_faults) to "${s.total}" + if (s.open > 0) stringResource(R.string.machine_faults_open, s.open) else "",
        stringResource(R.string.field_downtime) to if (s.downtime > 0) formatDowntime(s.downtime) else stringResource(R.string.not_given),
        types.takeIf { it.isNotEmpty() }?.let { stringResource(R.string.field_type) to if (it.size == 1) it[0].first.label else it.joinToString(" · ") { (t, n) -> "${t.label} $n" } },
        stringResource(R.string.machine_first) to "${shortDate(list.last().whenMillis)} (${ago(list.last().whenMillis)})",
        if (list.size > 1) stringResource(R.string.machine_last) to "${shortDate(list.first().whenMillis)} (${ago(list.first().whenMillis)})" else null,
    )
    Column(
        Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 16.dp).clip(RoundedCornerShape(12.dp)).background(Palette.surface1)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        rows.forEach { (k, v) ->
            Row {
                Text(k, Modifier.width(128.dp), color = Palette.inkVariant, fontSize = 15.sp)
                Text(v, fontWeight = FontWeight.Medium, fontSize = 15.sp)
            }
        }
    }
}
