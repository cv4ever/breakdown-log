package ao.ceramica.ocorrencias.data

import androidx.room.withTransaction
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import java.util.UUID

data class EntryWithHistory(val entry: Entry, val timeline: List<TimelineEvent>)

/** Every read and write of the logbook on this phone. Saves only append edits; entries are folded from them. */
class Repository(private val db: LogbookDatabase, private val onSaved: () -> Unit) {
    private val dao = db.dao()

    fun observeEntries(sector: Sector?, open: Boolean?, type: FaultType?, query: String) =
        dao.observeEntries(sector?.id, open, type?.id, searchKey(query.trim()))

    fun observeOpen(sector: Sector?) = dao.observeOpen(sector?.id)

    /** Open entries per sector id; keyed by id so a renamed sector keeps its count. */
    fun observeOpenCounts(): Flow<Map<String?, Int>> =
        dao.observeOpenCounts().map { rows -> rows.associate { it.sector to it.count } }

    fun observeUnsent() = dao.observeUnsent()

    fun observeEntry(id: String): Flow<EntryWithHistory?> = dao.observeEditsOf(id).map { rows ->
        if (rows.isEmpty()) null else rows.map { it.toEdit() }.let { EntryWithHistory(fold(it), timeline(it)) }
    }

    suspend fun recentMachines(sector: Sector) = dao.recentMachines(sector.id, 5)
    suspend fun recentMachinesAll() = dao.recentMachinesAll(20)
    suspend fun lastTypeOf(machine: String) = FaultType.of(dao.lastTypeOf(machine))
    suspend fun lastSector() = Sector.of(dao.lastSector())

    /** Records one save: one edit per changed field, sharing a batch. */
    suspend fun save(entryId: String, author: String, changes: Map<String, JsonElement>) {
        if (changes.isEmpty()) return
        val batchId = UUID.randomUUID().toString()
        val now = System.currentTimeMillis()
        val rows = changes.map { (field, value) ->
            EditRow(0, UUID.randomUUID().toString(), entryId, batchId, field, value.toString(), author, now, null)
        }
        db.withTransaction {
            dao.insertEdits(rows)
            for ((field, value) in changes) trackFile(entryId, field, value, mine = true)
            refold(entryId)
        }
        onSaved()
    }

    /** Deleting is one more edit: every phone hides the entry, and its history stays on the server. */
    suspend fun delete(entryId: String, author: String) = save(entryId, author, mapOf(Fields.DELETED to JsonPrimitive(true)))

    suspend fun restore(entryId: String, author: String) = save(entryId, author, mapOf(Fields.DELETED to JsonPrimitive(false)))

    /** Deleted entries, most recently deleted first; few enough to fold on every change. */
    fun observeDeleted(): Flow<List<Entry>> = dao.observeDeletedIds().map { ids ->
        ids.map { id -> fold(dao.editsOf(id).map { it.toEdit() }) }.filter { it.deleted }.sortedByDescending { it.deletion!!.at }
    }

    /** Every entry in the logbook, newest first, folded in full (photos and editors included) for export. */
    suspend fun allEntries(): List<Entry> = dao.entryIds().map { id -> fold(dao.editsOf(id).map { it.toEdit() }) }

    /** Every edit, for a backup. */
    suspend fun allEdits(): List<Edit> = dao.allEdits().map { it.toEdit() }

    /**
     * Adds a backup's edits this phone does not have, in the order they were made, and returns how many entries
     * on the list they brought or changed (deleted ones not counted). Their photos and recordings were already
     * written to this phone.
     */
    suspend fun importEdits(edits: List<Edit>): Int = db.withTransaction {
        val touched = LinkedHashSet<String>()
        for (e in edits) {
            if (dao.insertEditIfNew(EditRow.of(e)) == -1L) continue
            trackFile(e.entryId, e.field, e.value, mine = true)
            touched += e.entryId
        }
        touched.count { refold(it) }
    }

    /** Entries on the list, deleted ones not counted. */
    suspend fun entryCount() = dao.entryIds().size

    suspend fun unsentEdits(limit: Int) = dao.unsentEdits(limit)

    /**
     * After a server restore: marks edits and this phone's files as unsent again. [onlyAuthor] limits it to one
     * person's edits (non-admin phones; the server would put their name on anyone else's). The server ignores
     * ids it already has.
     */
    suspend fun prepareResend(onlyAuthor: String?) = db.withTransaction {
        if (onlyAuthor == null) dao.clearSeqs() else dao.clearSeqsOf(onlyAuthor)
        dao.resendPhotos()
        dao.resendAudio()
    }

    /** Stores server numbers for sent edits; the order of fields may change, so the entries are folded again. */
    suspend fun markSent(seqs: Map<String, Long>, entryIds: Set<String>) = db.withTransaction {
        for ((id, seq) in seqs) dao.setSeq(id, seq)
        for (id in entryIds) refold(id)
    }

    /** Merges a page of edits from the server: known ones get their number, new ones are added. */
    suspend fun applyPulled(edits: List<Edit>) = db.withTransaction {
        val touched = HashSet<String>()
        for (e in edits) {
            val seq = requireNotNull(e.seq) { "pulled edit without seq" }
            if (dao.setSeq(e.id, seq) == 0) dao.insertEdits(listOf(EditRow.of(e)))
            trackFile(e.entryId, e.field, e.value, mine = false)
            touched += e.entryId
        }
        for (id in touched) refold(id)
    }

    suspend fun photosToUpload() = dao.photosToUpload()
    suspend fun photosToDownload() = dao.photosToDownload()
    suspend fun markUploaded(id: String) = dao.markUploaded(id)
    suspend fun markLocal(id: String) = dao.markLocal(id)
    fun observeLocalPhotos() = dao.observeLocalPhotos()

    suspend fun audioToUpload() = dao.audioToUpload()
    suspend fun audioToDownload() = dao.audioToDownload()
    suspend fun markAudioUploaded(id: String) = dao.markAudioUploaded(id)
    suspend fun markAudioLocal(id: String) = dao.markAudioLocal(id)
    fun observeLocalAudio() = dao.observeLocalAudio()

    /** Photos and recordings named by an edit: ours are on the phone to send, others' are on the server to fetch. */
    private suspend fun trackFile(entryId: String, field: String, value: JsonElement, mine: Boolean) {
        if (field.startsWith(Fields.PHOTO_PREFIX) && (value as? JsonPrimitive)?.booleanOrNull == true) {
            dao.insertPhoto(PhotoRow(field.removePrefix(Fields.PHOTO_PREFIX), entryId, uploaded = !mine, local = mine))
        }
        if (field == Fields.RECORDING || field == Fields.FIX_RECORDING) {
            Recording.of(value)?.let { dao.insertAudio(AudioRow(it.id, entryId, uploaded = !mine, local = mine)) }
        }
    }

    /** Returns false when the entry is deleted and so left the list. */
    private suspend fun refold(entryId: String): Boolean {
        val entry = fold(dao.editsOf(entryId).map { it.toEdit() })
        if (entry.deleted) dao.deleteEntry(entryId) else dao.upsertEntry(EntryRow.of(entry))
        return !entry.deleted
    }
}
