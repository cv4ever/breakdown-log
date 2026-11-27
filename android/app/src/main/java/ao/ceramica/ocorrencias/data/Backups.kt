package ao.ceramica.ocorrencias.data

import android.content.Context
import android.net.Uri
import ao.ceramica.ocorrencias.speech.AudioFiles
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.IOException

/** Saves and restores the backup ZIP (data/Backup.kt) through a file the person picks: Drive, Downloads, a USB stick. */
class Backups(private val context: Context, private val repo: Repository, private val photos: PhotoStore, private val audio: AudioFiles) {
    private val prefs = context.getSharedPreferences("backup", Context.MODE_PRIVATE)
    private val lastSavedState = MutableStateFlow(prefs.getLong(LAST, 0))

    /** When this phone last saved a backup, in epoch millis; 0 if never. */
    val lastSaved: StateFlow<Long> = lastSavedState.asStateFlow()

    data class Saved(val entries: Int, val photos: Int)

    data class Restored(val file: BackupFile, val entries: Int)

    suspend fun save(uri: Uri, owner: String?): Saved = withContext(Dispatchers.IO) {
        val edits = repo.allEdits()
        val photoFiles = photos.all()
        val attachments = photoFiles.map { Backup.PHOTOS + it.name to it } + audio.all().map { Backup.AUDIO + it.name to it }
        val file = BackupFile(createdAt = System.currentTimeMillis(), owner = owner, catalog = Catalogs.current.value, edits = edits.map(BackupEdit::of))
        val out = context.contentResolver.openOutputStream(uri, "wt") ?: throw IOException("cannot write $uri")
        out.use { Backup.write(it, file, attachments) }
        val now = System.currentTimeMillis()
        prefs.edit().putLong(LAST, now).apply()
        lastSavedState.value = now
        Saved(repo.entryCount(), photoFiles.size)
    }

    /**
     * Restores a backup: [apply] takes its name and lists first, so the entries are filed under known sectors,
     * then its edits are added. Throws [BackupFormatException] when the file is not a backup of this app.
     * It runs to the end even when the caller's screen goes away: on first open, [apply] setting the name leaves
     * the start screen, and a half-restored log must not be the result.
     */
    suspend fun restore(uri: Uri, apply: (BackupFile) -> Unit): Restored = withContext(NonCancellable + Dispatchers.IO) {
        val input = context.contentResolver.openInputStream(uri) ?: throw IOException("cannot read $uri")
        val file = input.use {
            Backup.read(it) { path ->
                val name = path.substringAfter('/')
                when {
                    path.startsWith(Backup.PHOTOS) && name.endsWith(".jpg") -> photos.file(name.removeSuffix(".jpg"))
                    path.startsWith(Backup.AUDIO) && name.endsWith(".m4a") -> audio.file(name.removeSuffix(".m4a"))
                    else -> null
                }
            }
        }
        apply(file)
        // Oldest first, a batch in its saved order: the restored history folds as it was made.
        Restored(file, repo.importEdits(file.edits.sortedBy { it.editedAt }.map { it.toEdit() }))
    }

    private companion object {
        const val LAST = "lastSaved"
    }
}
