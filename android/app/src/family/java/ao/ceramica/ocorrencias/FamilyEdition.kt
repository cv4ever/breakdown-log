package ao.ceramica.ocorrencias

import android.app.Application
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ao.ceramica.ocorrencias.sync.Api
import ao.ceramica.ocorrencias.sync.NetworkMonitor
import ao.ceramica.ocorrencias.sync.SessionStore
import ao.ceramica.ocorrencias.sync.SyncScheduler
import ao.ceramica.ocorrencias.sync.Syncer
import ao.ceramica.ocorrencias.sync.appInfo
import ao.ceramica.ocorrencias.ui.InviteScreen
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import ao.ceramica.ocorrencias.data.CatalogStore
import ao.ceramica.ocorrencias.data.Catalogs
import ao.ceramica.ocorrencias.data.Templates

fun createEdition(app: Application, graph: Graph): Edition = FamilyEdition(app, graph)

/** The factory's shared log: an invite code names this phone, and edits sync through Carlos's server. */
class FamilyEdition(app: Application, graph: Graph) : Edition, Sync {
    private val scope = MainScope()
    val sessions = SessionStore(app)
    val api = Api(sessions, appInfo(app))
    private val scheduler = SyncScheduler(app)
    private val network = NetworkMonitor(app)
    val syncer = Syncer(graph.repo, api, sessions, graph.photos, graph.audio)

    override val author: StateFlow<String?> =
        sessions.session.map { it?.name }.stateIn(scope, SharingStarted.Eagerly, sessions.session.value?.name)
    override val admin: Boolean get() = sessions.session.value?.admin == true
    override val sync: Sync get() = this
    override val catalogStore: CatalogStore? get() = null
    override val applyBackup: ((ao.ceramica.ocorrencias.data.BackupFile) -> Unit)? get() = null
    override val playUpdates = ao.ceramica.ocorrencias.ui.PlayStoreUpdates(app)

    init {
        // Paulo's sectors and types are fixed: every phone must show the same tabs for the shared log.
        Catalogs.set(Templates.CERAMICS.copy(place = "uma fábrica de cerâmica em Angola"))
    }

    override val state = combine(network.online, scheduler.running, graph.repo.observeUnsent(), ::SyncState)
    override val lastSync: Long get() = sessions.lastSync
    override val updateRequired: StateFlow<Boolean> get() = sessions.updateRequired

    override fun start() {
        scheduler.schedulePeriodic()
        // Coming back from the factory floor: send what waited at once, not after a retry delay.
        network.online.drop(1).filter { it }.onEach { scheduler.requestOnReconnect() }.launchIn(scope)
    }

    override fun requestNow() = scheduler.requestNow()

    @Composable
    override fun Gate(content: @Composable () -> Unit) {
        val session by sessions.session.collectAsStateWithLifecycle()
        val revoked by sessions.revoked.collectAsStateWithLifecycle()
        if (session == null || revoked) InviteScreen(this, revoked) else content()
    }

    @Composable
    override fun PeopleScreen(onBack: () -> Unit) = ao.ceramica.ocorrencias.ui.PeopleScreen(this, onBack)
}
