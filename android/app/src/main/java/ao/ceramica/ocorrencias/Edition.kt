package ao.ceramica.ocorrencias

import ao.ceramica.ocorrencias.data.BackupFile
import ao.ceramica.ocorrencias.data.CatalogStore
import androidx.compose.runtime.Composable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

/**
 * What the two builds do differently (docs/public-app.md). The family build shares one log through
 * Carlos's server; the public build keeps the log on this phone and carries no server code at all.
 * Each flavor source set provides `createEdition(app, graph)`.
 */
interface Edition {
    /** Who edits on this phone, written into every edit. Null until [Gate] has set it. */
    val author: StateFlow<String?>

    /** Sees the deleted entries and, with sync, the people screen. */
    val admin: Boolean

    /** The shared log; null in the public build. */
    val sync: Sync?

    /**
     * The sectors and types the person edits; null where the lists are fixed (family: Paulo's factory). Either way
     * the edition has set [ao.ceramica.ocorrencias.data.Catalogs] by the time [Gate] shows the app.
     */
    val catalogStore: CatalogStore?

    /**
     * Takes a restored backup's person and lists (data/Backups.kt); null where the server keeps the log
     * (family), so there is no backup screen.
     */
    val applyBackup: ((BackupFile) -> Unit)?

    /** Play's in-app update; null in the public build, which carries no Play library (F-Droid builds it). */
    val playUpdates: PlayUpdates?

    /** The edition's start screen until this phone is ready, then [content]. */
    @Composable
    fun Gate(content: @Composable () -> Unit)
}

data class SyncState(val online: Boolean, val running: Boolean, val unsent: Int)

/** Sending and fetching edits through the server, and the people who share the log. */
interface Sync {
    val state: Flow<SyncState>

    /** When the last sync run finished, in epoch millis; 0 before the first one. */
    val lastSync: Long

    /** The server refuses this app version: what is recorded stays on the phone until the update. */
    val updateRequired: StateFlow<Boolean>

    /** At app start: periodic runs, and a run as soon as the network returns. */
    fun start()

    /** A run now if there is a network, else as soon as there is one. */
    fun requestNow()

    /** Admins: who has access, invites, revoking a lost phone. */
    @Composable
    fun PeopleScreen(onBack: () -> Unit)
}

/** Play's in-app update, for phones installed from the Play Store. */
interface PlayUpdates {
    /** True when Play has a newer version this phone can install from inside the app. */
    val available: StateFlow<Boolean>

    /** Asks Play, which answers only with a network; offline the banner simply stays away. */
    fun check()

    fun start(launcher: androidx.activity.result.ActivityResultLauncher<androidx.activity.result.IntentSenderRequest>)
}
