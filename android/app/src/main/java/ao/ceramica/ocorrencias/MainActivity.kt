package ao.ceramica.ocorrencias

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.SystemBarStyle
import androidx.compose.ui.graphics.toArgb
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import ao.ceramica.ocorrencias.data.Sector
import ao.ceramica.ocorrencias.ui.DetailScreen
import ao.ceramica.ocorrencias.ui.DetailViewModel
import ao.ceramica.ocorrencias.ui.FormMode
import ao.ceramica.ocorrencias.ui.FormScreen
import ao.ceramica.ocorrencias.ui.FormViewModel
import ao.ceramica.ocorrencias.ui.ListScreen
import ao.ceramica.ocorrencias.ui.RecordScreen
import ao.ceramica.ocorrencias.ui.RecordViewModel
import ao.ceramica.ocorrencias.ui.VoiceScreen
import ao.ceramica.ocorrencias.ui.ListViewModel
import ao.ceramica.ocorrencias.ui.OcorrenciasTheme
import ao.ceramica.ocorrencias.ui.DeletedScreen
import ao.ceramica.ocorrencias.ui.DeletedViewModel
import ao.ceramica.ocorrencias.ui.CatalogScreen
import ao.ceramica.ocorrencias.ui.BackupScreen
import ao.ceramica.ocorrencias.ui.AboutScreen
import ao.ceramica.ocorrencias.ui.Notice
import ao.ceramica.ocorrencias.ui.Palette
import ao.ceramica.ocorrencias.ui.UpdateCards
import ao.ceramica.ocorrencias.ui.MachineScreen
import ao.ceramica.ocorrencias.ui.MachineViewModel

class MainActivity : ComponentActivity() {
    override fun attachBaseContext(newBase: android.content.Context) = super.attachBaseContext(L10n.wrap(newBase))

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Light bars with dark icons on the cream surface.
        val bars = SystemBarStyle.light(Palette.surface.toArgb(), Palette.surface.toArgb())
        enableEdgeToEdge(statusBarStyle = bars, navigationBarStyle = bars)
        val graph = (application as App).graph
        graph.edition.sync?.requestNow()
        setContent {
            OcorrenciasTheme {
                Box(Modifier.fillMaxSize().background(Palette.surface).safeDrawingPadding()) {
                    graph.edition.Gate { Navigation(graph) }
                }
            }
        }
    }
}

/** Machine names are free text: encoded so "Motor 1/2" stays one argument. */
private fun machineRoute(sector: Sector?, machine: String) = "machine?sector=${sector?.id.orEmpty()}&name=${android.net.Uri.encode(machine)}"

@Composable
private fun Navigation(graph: Graph) {
    val nav = rememberNavController()
    var message by remember { mutableStateOf<Notice?>(null) }
    /** Back to the list; an entry deleted on this phone can be undone from there. */
    fun deleted(id: String, undoable: Boolean) {
        message = Notice(L10n.s(R.string.entry_deleted), restoreId = id.takeIf { undoable })
        nav.popBackStack("list", inclusive = false)
    }
    NavHost(nav, startDestination = "list") {
        composable("list") {
            val vm = viewModel { ListViewModel(graph) }
            ListScreen(
                vm,
                onOpen = { nav.navigate("detail/$it") },
                // Typing is the default; a phone with the voice models records instead (docs/public-app.md, P5).
                onRecord = { s ->
                    val sector = s?.id.orEmpty()
                    nav.navigate(if (graph.models.ready.value) "record?mode=NEW&sector=$sector" else "form?mode=NEW&id=&sector=$sector")
                },
                onVoice = { nav.navigate("voice") },
                onPeople = { nav.navigate("people") },
                onDeletedList = { nav.navigate("deleted") },
                onAbout = { nav.navigate("about") },
                onBackup = graph.edition.applyBackup?.let { { nav.navigate("backup") } },
                onCatalog = graph.edition.catalogStore?.let { { nav.navigate("catalog") } },
                onMachine = { sector, machine -> nav.navigate(machineRoute(sector, machine)) },
                message = message,
                onMessageShown = { message = null },
                banner = { UpdateCards(graph) },
            )
        }
        composable("detail/{id}") { entry ->
            val id = entry.arguments!!.getString("id")!!
            val vm = viewModel { DetailViewModel(graph, id) }
            DetailScreen(
                vm,
                onBack = { nav.popBackStack() },
                onEdit = { nav.navigate("form?mode=EDIT&id=$id") },
                onRecordFix = { nav.navigate("record?mode=FIX&id=$id") },
                onWriteFix = { nav.navigate("form?mode=FIX&id=$id") },
                onMachine = { machine -> nav.navigate(machineRoute(vm.entry.value?.entry?.sector, machine)) },
                onDeleted = { undoable -> deleted(id, undoable) },
            )
        }
        composable("machine?sector={sector}&name={name}") { entry ->
            val args = entry.arguments!!
            val sector = Sector.of(args.getString("sector"))
            val name = args.getString("name").orEmpty()
            val vm = viewModel { MachineViewModel(graph, sector, name) }
            MachineScreen(vm, onBack = { nav.popBackStack() }, onOpen = { nav.navigate("detail/$it") })
        }
        composable("record?mode={mode}&id={id}&sector={sector}") { entry ->
            val args = entry.arguments!!
            val mode = FormMode.valueOf(args.getString("mode") ?: "NEW")
            val id = args.getString("id")?.takeIf { it.isNotEmpty() }
            val sector = args.getString("sector").orEmpty()
            val form = "form?mode=$mode&id=${id.orEmpty()}&sector=$sector"
            fun replaceWith(route: String) = nav.navigate(route) { popUpTo(entry.destination.id) { inclusive = true } }
            val vm = viewModel { RecordViewModel(graph, mode, id) }
            RecordScreen(
                vm,
                onDone = { outcome ->
                    graph.pendingRecording = outcome
                    replaceWith(form)
                },
                onTypeInstead = { replaceWith(form) },
                onRetry = { replaceWith("record?mode=$mode&id=${id.orEmpty()}&sector=$sector") },
                onCancel = { nav.popBackStack() },
            )
        }
        composable("voice") { VoiceScreen(graph) { nav.popBackStack() } }
        composable("form?mode={mode}&id={id}&sector={sector}") { entry ->
            val args = entry.arguments!!
            val mode = FormMode.valueOf(args.getString("mode") ?: "NEW")
            val id = args.getString("id")?.takeIf { it.isNotEmpty() }
            val sector = Sector.of(args.getString("sector"))
            val vm = viewModel { FormViewModel(graph, id, mode, sector) }
            FormScreen(vm, onDone = { saved ->
                if (saved != null) message = Notice(saved)
                // A new entry lands on the list; an edit returns to its detail.
                nav.popBackStack()
            }, onDeleted = { id?.let { deleted(it, undoable = true) } })
        }
        graph.edition.sync?.let { sync -> composable("people") { sync.PeopleScreen { nav.popBackStack() } } }
        composable("deleted") { DeletedScreen(viewModel { DeletedViewModel(graph) }) { nav.popBackStack() } }
        graph.edition.catalogStore?.let { store -> composable("catalog") { CatalogScreen(store) { nav.popBackStack() } } }
        graph.edition.applyBackup?.let { apply -> composable("backup") { BackupScreen(graph, apply) { nav.popBackStack() } } }
        composable("about") { AboutScreen(showPrivacy = graph.edition.sync == null) { nav.popBackStack() } }
    }
}
