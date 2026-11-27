package ao.ceramica.ocorrencias.sync

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import ao.ceramica.ocorrencias.App
import ao.ceramica.ocorrencias.FamilyEdition
import ao.ceramica.ocorrencias.data.Edit
import ao.ceramica.ocorrencias.data.PhotoStore
import ao.ceramica.ocorrencias.data.Repository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import ao.ceramica.ocorrencias.speech.AudioFiles
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import java.io.IOException
import java.time.Instant
import java.util.concurrent.TimeUnit

/** One sync run: push unsent edits, upload photos and recordings, pull everything new, fetch missing files. */
class Syncer(
    private val repo: Repository,
    private val api: Api,
    private val sessions: SessionStore,
    private val photos: PhotoStore,
    private val audio: AudioFiles,
) {
    suspend fun run() {
        push()
        uploadFiles()
        if (!pull()) {
            // The server was restored from a backup and lost recent edits: this phone holds them, so it
            // sends everything again (the server keeps what it already has) and pulls from the start.
            val session = sessions.session.value ?: return
            repo.prepareResend(if (session.admin) null else session.name)
            push()
            uploadFiles()
            pull()
        }
        for (p in repo.photosToDownload()) {
            if (fetch(Api.FileKind.PHOTO, p.id, photos.file(p.id))) repo.markLocal(p.id)
        }
        for (a in repo.audioToDownload()) {
            if (fetch(Api.FileKind.AUDIO, a.id, audio.file(a.id))) repo.markAudioLocal(a.id)
        }
        sessions.lastSync = System.currentTimeMillis()
    }

    private suspend fun uploadFiles() {
        // A file that is gone can never be sent; marking it keeps it from blocking the queue.
        for (p in repo.photosToUpload()) {
            photos.file(p.id).takeIf { it.exists() }?.let { api.upload(Api.FileKind.PHOTO, p.id, it) }
            repo.markUploaded(p.id)
        }
        for (a in repo.audioToUpload()) {
            audio.file(a.id).takeIf { it.exists() }?.let { api.upload(Api.FileKind.AUDIO, a.id, it) }
            repo.markAudioUploaded(a.id)
        }
    }

    /** False when the author's phone has not uploaded the file yet; the next run tries again. */
    private suspend fun fetch(kind: Api.FileKind, id: String, target: java.io.File) = try {
        api.download(kind, id, target)
        true
    } catch (e: ApiException) {
        if (e.code != 404) throw e
        false
    }

    private suspend fun push() {
        while (true) {
            val rows = repo.unsentEdits(PAGE)
            if (rows.isEmpty()) return
            val result = api.push(rows.map {
                ApiEdit(it.id, it.entryId, it.batchId, it.field, it.toEdit().value, Instant.ofEpochMilli(it.editedAt).toString(), it.author)
            })
            repo.markSent(result.seqs, rows.map { it.entryId }.toSet())
            if (rows.size < PAGE) return
        }
    }

    /** False when the server says it was restored from a backup; the cursor is then back at the start. */
    private suspend fun pull(): Boolean {
        while (true) {
            val page = api.pull(sessions.cursor, PAGE, sessions.cursorId)
            if (page.reset) {
                sessions.cursor = 0
                sessions.cursorId = null
                return false
            }
            if (page.edits.isNotEmpty()) repo.applyPulled(page.edits.map {
                Edit(it.id, it.entryId, it.batchId, it.field, it.value, it.author.orEmpty(), Instant.parse(it.editedAt).toEpochMilli(), it.seq, 0)
            })
            sessions.cursor = page.last
            page.edits.lastOrNull()?.let { sessions.cursorId = it.id }
            if (page.edits.size < PAGE) return true
        }
    }

    private companion object {
        const val PAGE = 500
    }
}

class SyncWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val edition = (applicationContext as App).graph.edition as FamilyEdition
        if (edition.sessions.session.value == null || edition.sessions.revoked.value) return Result.success()
        return try {
            edition.syncer.run()
            Result.success()
        } catch (e: ApiException) {
            // Revoked, or too old for the server: retrying cannot help until the person acts.
            if (e.code == 401 || e.code == 426) Result.failure() else Result.retry()
        } catch (e: IOException) {
            Result.retry()
        }
    }
}

/** Starts sync runs whenever there is a network: after saves, at app start and every 15 minutes. */
class SyncScheduler(context: Context) {
    private val work = WorkManager.getInstance(context)
    private val online = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

    /** After a save or at start. A save during a run queues one more run after it. */
    fun requestNow() = enqueue(ExistingWorkPolicy.APPEND_OR_REPLACE)

    /** When the network returns: replaces a run that is waiting out a retry delay from the offline time. */
    fun requestOnReconnect() = enqueue(ExistingWorkPolicy.REPLACE)

    private fun enqueue(policy: ExistingWorkPolicy) {
        val request = OneTimeWorkRequestBuilder<SyncWorker>()
            .setConstraints(online)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .build()
        work.enqueueUniqueWork(NOW, policy, request)
    }

    fun schedulePeriodic() {
        val request = PeriodicWorkRequestBuilder<SyncWorker>(15, TimeUnit.MINUTES).setConstraints(online).build()
        work.enqueueUniquePeriodicWork(PERIODIC, ExistingPeriodicWorkPolicy.KEEP, request)
    }

    val running: Flow<Boolean> = work.getWorkInfosForUniqueWorkFlow(NOW).map { infos ->
        infos.any { it.state == WorkInfo.State.RUNNING }
    }

    private companion object {
        const val NOW = "sync"
        const val PERIODIC = "sync-periodic"
    }
}

/**
 * Whether the phone has a validated internet connection right now. VPNs are ignored: a VPN app
 * such as Tailscale stays "validated" with no Wi-Fi or mobile data under it.
 */
class NetworkMonitor(context: Context) {
    private val validated = java.util.concurrent.ConcurrentHashMap.newKeySet<Network>()
    private val state = MutableStateFlow(false)
    val online: StateFlow<Boolean> = state

    init {
        val request = NetworkRequest.Builder()
            .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .addCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
            .build()
        context.getSystemService(ConnectivityManager::class.java).registerNetworkCallback(request, object : ConnectivityManager.NetworkCallback() {
            override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
                if (caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)) validated += network else validated -= network
                state.value = validated.isNotEmpty()
            }

            override fun onLost(network: Network) {
                validated -= network
                state.value = validated.isNotEmpty()
            }
        })
    }
}
