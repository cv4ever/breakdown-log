package ao.ceramica.ocorrencias.data

import android.content.Context
import ao.ceramica.ocorrencias.L10n
import ao.ceramica.ocorrencias.R
import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Upsert
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement

@Entity(tableName = "edits", indices = [Index(value = ["id"], unique = true), Index("entryId"), Index("seq")])
data class EditRow(
    @PrimaryKey(autoGenerate = true) val localId: Long = 0,
    val id: String,
    val entryId: String,
    val batchId: String,
    val field: String,
    val valueJson: String,
    val author: String,
    val editedAt: Long,
    val seq: Long?,
) {
    fun toEdit() = Edit(id, entryId, batchId, field, Json.parseToJsonElement(valueJson), author, editedAt, seq, localId)

    companion object {
        fun of(e: Edit) = EditRow(0, e.id, e.entryId, e.batchId, e.field, e.value.toString(), e.author, e.editedAt, e.seq)
    }
}

/** The folded state of each entry, kept for lists, counts and search. */
@Entity(tableName = "entries", indices = [Index("sector"), Index("whenMillis")])
data class EntryRow(
    @PrimaryKey val id: String,
    val sector: String?,
    val machine: String?,
    val type: String?,
    val title: String?,
    val fault: String?,
    val fix: String?,
    val whenMillis: Long,
    val downtime: Int?,
    val open: Boolean,
    val photoCount: Int,
    val createdBy: String,
    val searchText: String,
) {
    val heading get() = title?.takeIf { it.isNotBlank() } ?: machine ?: L10n.s(R.string.no_machine)

    companion object {
        fun of(e: Entry) = EntryRow(
            e.id, e.sectorId, e.machine, e.typeId, e.title, e.fault, e.fix, e.whenMillis, e.downtime, e.open,
            e.photos.size, e.createdBy,
            searchKey(listOfNotNull(e.machine, e.title, e.fault, e.fix, e.sector?.label, e.type?.label).joinToString(" ")),
        )
    }
}

/** [uploaded]: the server has it. [local]: the file is on this phone. */
@Entity(tableName = "photos", indices = [Index("entryId")])
data class PhotoRow(
    @PrimaryKey val id: String,
    val entryId: String,
    val uploaded: Boolean,
    val local: Boolean,
)

/** Recordings kept with entries, synced like photos. */
@Entity(tableName = "audio", indices = [Index("entryId")])
data class AudioRow(
    @PrimaryKey val id: String,
    val entryId: String,
    val uploaded: Boolean,
    val local: Boolean,
)

data class SectorCount(val sector: String?, @ColumnInfo(name = "n") val count: Int)

@Dao
interface LogbookDao {
    @Insert
    suspend fun insertEdits(edits: List<EditRow>)

    /** -1 when an edit with the same id is already here: restoring a backup twice adds nothing. */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertEditIfNew(edit: EditRow): Long

    /** Every edit, deleted entries' included, in the order they were made on this phone. */
    @Query("SELECT * FROM edits ORDER BY localId")
    suspend fun allEdits(): List<EditRow>

    @Query("UPDATE edits SET seq = :seq WHERE id = :id")
    suspend fun setSeq(id: String, seq: Long): Int

    @Query("SELECT * FROM edits WHERE entryId = :entryId")
    suspend fun editsOf(entryId: String): List<EditRow>

    @Query("SELECT * FROM edits WHERE entryId = :entryId")
    fun observeEditsOf(entryId: String): Flow<List<EditRow>>

    @Query("SELECT * FROM edits WHERE seq IS NULL ORDER BY localId LIMIT :limit")
    suspend fun unsentEdits(limit: Int): List<EditRow>

    @Upsert
    suspend fun upsertEntry(entry: EntryRow)

    @Query("DELETE FROM entries WHERE id = :id")
    suspend fun deleteEntry(id: String)

    @Query("UPDATE edits SET seq = NULL")
    suspend fun clearSeqs()

    @Query("UPDATE edits SET seq = NULL WHERE author = :author")
    suspend fun clearSeqsOf(author: String)

    @Query("UPDATE photos SET uploaded = 0 WHERE local = 1")
    suspend fun resendPhotos()

    @Query("UPDATE audio SET uploaded = 0 WHERE local = 1")
    suspend fun resendAudio()

    @Query("SELECT id FROM entries ORDER BY whenMillis DESC")
    suspend fun entryIds(): List<String>

    @Query("SELECT DISTINCT entryId FROM edits WHERE field = 'deleted'")
    fun observeDeletedIds(): Flow<List<String>>

    @Query(
        """SELECT * FROM entries
        WHERE (:sector IS NULL OR sector = :sector)
          AND (:open IS NULL OR open = :open)
          AND (:type IS NULL OR type = :type)
          AND (:query = '' OR searchText LIKE '%' || :query || '%')
        ORDER BY whenMillis DESC"""
    )
    fun observeEntries(sector: String?, open: Boolean?, type: String?, query: String): Flow<List<EntryRow>>

    @Query("SELECT * FROM entries WHERE open = 1 AND (:sector IS NULL OR sector = :sector) ORDER BY whenMillis")
    fun observeOpen(sector: String?): Flow<List<EntryRow>>

    @Query("SELECT sector, COUNT(*) AS n FROM entries WHERE open = 1 GROUP BY sector")
    fun observeOpenCounts(): Flow<List<SectorCount>>

    @Query(
        """SELECT machine FROM entries WHERE sector = :sector AND machine IS NOT NULL
        GROUP BY machine ORDER BY MAX(whenMillis) DESC LIMIT :limit"""
    )
    suspend fun recentMachines(sector: String, limit: Int): List<String>

    @Query("SELECT type FROM entries WHERE machine = :machine AND type IS NOT NULL ORDER BY whenMillis DESC LIMIT 1")
    suspend fun lastTypeOf(machine: String): String?

    @Query("SELECT machine FROM entries WHERE machine IS NOT NULL GROUP BY machine ORDER BY MAX(whenMillis) DESC LIMIT :limit")
    suspend fun recentMachinesAll(limit: Int): List<String>

    @Query("SELECT sector FROM entries WHERE sector IS NOT NULL ORDER BY whenMillis DESC LIMIT 1")
    suspend fun lastSector(): String?

    @Query(
        """SELECT (SELECT COUNT(*) FROM edits WHERE seq IS NULL) + (SELECT COUNT(*) FROM photos WHERE uploaded = 0)
        + (SELECT COUNT(*) FROM audio WHERE uploaded = 0)"""
    )
    fun observeUnsent(): Flow<Int>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertPhoto(photo: PhotoRow)

    @Query("SELECT * FROM photos WHERE uploaded = 0 AND local = 1")
    suspend fun photosToUpload(): List<PhotoRow>

    @Query("SELECT * FROM photos WHERE local = 0")
    suspend fun photosToDownload(): List<PhotoRow>

    @Query("UPDATE photos SET uploaded = 1 WHERE id = :id")
    suspend fun markUploaded(id: String)

    @Query("UPDATE photos SET local = 1 WHERE id = :id")
    suspend fun markLocal(id: String)

    @Query("SELECT id FROM photos WHERE local = 1")
    fun observeLocalPhotos(): Flow<List<String>>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAudio(audio: AudioRow)

    @Query("SELECT * FROM audio WHERE uploaded = 0 AND local = 1")
    suspend fun audioToUpload(): List<AudioRow>

    @Query("SELECT * FROM audio WHERE local = 0")
    suspend fun audioToDownload(): List<AudioRow>

    @Query("UPDATE audio SET uploaded = 1 WHERE id = :id")
    suspend fun markAudioUploaded(id: String)

    @Query("UPDATE audio SET local = 1 WHERE id = :id")
    suspend fun markAudioLocal(id: String)

    @Query("SELECT id FROM audio WHERE local = 1")
    fun observeLocalAudio(): Flow<List<String>>
}

@Database(entities = [EditRow::class, EntryRow::class, PhotoRow::class, AudioRow::class], version = 3)
abstract class LogbookDatabase : RoomDatabase() {
    abstract fun dao(): LogbookDao

    companion object {
        /** Version 2 (milestone 2) adds recordings. */
        private val V1_TO_V2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE IF NOT EXISTS `audio` (`id` TEXT NOT NULL, `entryId` TEXT NOT NULL, `uploaded` INTEGER NOT NULL, `local` INTEGER NOT NULL, PRIMARY KEY(`id`))")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_audio_entryId` ON `audio` (`entryId`)")
            }
        }

        /**
         * Version 3 (0.4.0) deletes entries. Older versions stored `deleted` edits without folding them,
         * so entries whose last `deleted` edit is true leave the list now. Unsent edits count as newest, as in fold.
         */
        private val V2_TO_V3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """DELETE FROM entries WHERE id IN (
                        SELECT d.entryId FROM edits d WHERE d.field = 'deleted' AND d.valueJson = 'true'
                        AND NOT EXISTS (
                            SELECT 1 FROM edits l WHERE l.entryId = d.entryId AND l.field = 'deleted'
                            AND (IFNULL(l.seq, 9223372036854775807) > IFNULL(d.seq, 9223372036854775807)
                                OR (IFNULL(l.seq, 9223372036854775807) = IFNULL(d.seq, 9223372036854775807) AND l.localId > d.localId))
                        )
                    )"""
                )
            }
        }

        fun open(context: Context) = Room.databaseBuilder(context, LogbookDatabase::class.java, "logbook.db")
            .addMigrations(V1_TO_V2, V2_TO_V3).build()
    }
}
