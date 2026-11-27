package ao.ceramica.ocorrencias.data

import ao.ceramica.ocorrencias.L10n
import ao.ceramica.ocorrencias.R
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import java.text.Normalizer
import java.time.Instant

/** Field names of an edit; see docs/sync.md. */
object Fields {
    const val SECTOR = "sector"
    const val MACHINE = "machine"
    const val TYPE = "type"
    const val TITLE = "title"
    const val FAULT = "fault"
    const val FIX = "fix"
    const val WHEN = "when"
    const val DOWNTIME = "downtime"
    const val OPEN = "open"
    const val RECORDING = "recording"
    const val FIX_RECORDING = "fixRecording"
    const val DELETED = "deleted"
    const val PHOTO_PREFIX = "photo:"

    fun photo(id: String) = PHOTO_PREFIX + id

    /** Fields this version knows; the UI names them (ui/Format.kt fieldLabel). Photos are PHOTO_PREFIX fields. */
    val KNOWN = setOf(SECTOR, MACHINE, TYPE, TITLE, FAULT, FIX, WHEN, DOWNTIME, OPEN, RECORDING, FIX_RECORDING, DELETED)
}

/** A voice recording kept with an entry: its audio file id, length and what Parakeet heard. */
@Serializable
data class Recording(val id: String, val seconds: Int, val transcript: String) {
    fun toJson(): JsonElement = Json.encodeToJsonElement(serializer(), this)

    companion object {
        fun of(value: JsonElement?): Recording? =
            (value as? JsonObject)?.let { runCatching { Json.decodeFromJsonElement(serializer(), it) }.getOrNull() }
    }
}

/** One field change. [seq] is null until the server has it. */
data class Edit(
    val id: String,
    val entryId: String,
    val batchId: String,
    val field: String,
    val value: JsonElement,
    val author: String,
    val editedAt: Long,
    val seq: Long?,
    val localId: Long,
)

/** An entry as the edits currently describe it. */
data class Entry(
    val id: String,
    /** Kept as the id the edits hold, even when this phone's lists do not know it (yet): a restore brings the lists after the edits. */
    val sectorId: String?,
    val machine: String?,
    val typeId: String?,
    val title: String?,
    val fault: String?,
    val fix: String?,
    val whenMillis: Long,
    val downtime: Int?,
    val open: Boolean,
    val photos: List<String>,
    val recording: Recording?,
    val fixRecording: Recording?,
    val createdBy: String,
    val createdAt: Long,
    val updatedAt: Long,
    val editors: List<String>,
    val pending: Boolean,
    /** Who deleted the entry and when; null while it is in the logbook. Its edits stay, so it can be restored. */
    val deletion: Deletion?,
) {
    /** The title, else the machine; null when neither was given. */
    val headingOrNull get() = title?.takeIf { it.isNotBlank() } ?: machine
    val heading get() = headingOrNull ?: L10n.s(R.string.no_machine)
    val sector get() = Sector.of(sectorId)
    val type get() = FaultType.of(typeId)
    val deleted get() = deletion != null
}

data class Deletion(val by: String, val at: Long)

enum class EventKind { FAULT, BACK, SOLVED, EDIT, DELETED, RESTORED }

/**
 * One line of an entry's history; the UI words it. [author] is who did it (null for a fix saved with the entry),
 * [minutes] the downtime of BACK, [fields] the fields an EDIT changed, [heading] the entry's title or machine.
 */
data class TimelineEvent(
    val at: Long,
    val kind: EventKind,
    val author: String? = null,
    val minutes: Int = 0,
    val fields: List<String> = emptyList(),
    val heading: String? = null,
)

private fun JsonElement.string() = (this as? JsonPrimitive)?.takeIf { it !is JsonNull }?.contentOrNull?.takeIf { it.isNotBlank() }

/** Server order first, then unsent edits in the order they were made. */
private val editOrder = compareBy<Edit>({ it.seq ?: Long.MAX_VALUE }, { it.localId })

/** Folds an entry's edits into its current state; the last edit of each field wins. */
fun fold(edits: List<Edit>): Entry {
    require(edits.isNotEmpty()) { "an entry needs at least one edit" }
    val ordered = edits.sortedWith(editOrder)
    val values = HashMap<String, JsonElement>()
    for (e in ordered) values[e.field] = e.value
    val first = edits.minWith(compareBy({ it.editedAt }, { it.localId }))
    val photoAdded = edits.filter { it.field.startsWith(Fields.PHOTO_PREFIX) }
        .groupBy { it.field }.mapValues { (_, list) -> list.minOf { it.editedAt } }
    val photos = values.filter { (k, v) -> k.startsWith(Fields.PHOTO_PREFIX) && (v as? JsonPrimitive)?.booleanOrNull == true }
        .keys.sortedBy { photoAdded[it] }.map { it.removePrefix(Fields.PHOTO_PREFIX) }
    return Entry(
        id = first.entryId,
        sectorId = values[Fields.SECTOR]?.string(),
        machine = values[Fields.MACHINE]?.string(),
        typeId = values[Fields.TYPE]?.string(),
        title = values[Fields.TITLE]?.string(),
        fault = values[Fields.FAULT]?.string(),
        fix = values[Fields.FIX]?.string(),
        whenMillis = values[Fields.WHEN]?.string()?.let { runCatching { Instant.parse(it).toEpochMilli() }.getOrNull() } ?: first.editedAt,
        downtime = (values[Fields.DOWNTIME] as? JsonPrimitive)?.intOrNull,
        open = (values[Fields.OPEN] as? JsonPrimitive)?.booleanOrNull ?: true,
        photos = photos,
        recording = Recording.of(values[Fields.RECORDING]),
        fixRecording = Recording.of(values[Fields.FIX_RECORDING]),
        createdBy = first.author,
        createdAt = first.editedAt,
        updatedAt = edits.maxOf { it.editedAt },
        editors = edits.filter { it.batchId != first.batchId }.map { it.author }.distinct(),
        pending = edits.any { it.seq == null },
        deletion = ordered.lastOrNull { it.field == Fields.DELETED }
            ?.takeIf { (it.value as? JsonPrimitive)?.booleanOrNull == true }?.let { Deletion(it.author, it.editedAt) },
    )
}

/** The entry's history, oldest first, from its batches of edits. */
fun timeline(edits: List<Edit>): List<TimelineEvent> {
    val entry = fold(edits)
    val batches = edits.groupBy { it.batchId }.values.sortedBy { batch -> batch.minOf { it.editedAt } }
    val events = mutableListOf<TimelineEvent>()
    events += TimelineEvent(entry.whenMillis, EventKind.FAULT, author = batches.first().first().author, heading = entry.headingOrNull)
    entry.downtime?.takeIf { it > 0 }?.let {
        events += TimelineEvent(entry.whenMillis + it * 60_000L, EventKind.BACK, minutes = it)
    }
    // Replay the batches to know whether each one closed the entry or changed it.
    var open = true
    batches.forEachIndexed { index, batch ->
        val at = batch.minOf { it.editedAt }
        val author = batch.first().author
        val closes = batch.any { it.field == Fields.OPEN && (it.value as? JsonPrimitive)?.booleanOrNull == false }
        val reopens = batch.any { it.field == Fields.OPEN && (it.value as? JsonPrimitive)?.booleanOrNull == true }
        if (closes && open) events += TimelineEvent(at, EventKind.SOLVED, author = author.takeIf { index > 0 })
        if (index > 0) {
            // The fix, its recording and the closing are the "fix recorded" line, not an edit.
            // Fields this version has no name for (added by a newer app) are left out; photos count as one.
            val changed = batch.map { it.field }.filterNot { closes && open && it in setOf(Fields.FIX, Fields.OPEN, Fields.FIX_RECORDING) }
                .filter { it != Fields.DELETED && (it in Fields.KNOWN || it.startsWith(Fields.PHOTO_PREFIX)) }
                .map { if (it.startsWith(Fields.PHOTO_PREFIX)) Fields.PHOTO_PREFIX else it }.distinct()
            if (changed.isNotEmpty()) events += TimelineEvent(at, EventKind.EDIT, author = author, fields = changed)
        }
        batch.firstOrNull { it.field == Fields.DELETED }?.let {
            val restored = (it.value as? JsonPrimitive)?.booleanOrNull != true
            events += TimelineEvent(at, if (restored) EventKind.RESTORED else EventKind.DELETED, author = author)
        }
        if (closes) open = false
        if (reopens) open = true
    }
    return events.sortedBy { it.at }
}

/** "45 min", "2 h", "1 h 35 min", with no-break spaces so a duration never splits across lines. */
fun formatDowntime(minutes: Int): String = when {
    minutes == 0 -> L10n.s(R.string.downtime_none)
    minutes < 60 -> "$minutes\u00A0min"
    minutes % 60 == 0 -> "${minutes / 60}\u00A0h"
    else -> "${minutes / 60}\u00A0h\u00A0${minutes % 60}\u00A0min"
}

/** Lowercase without accents, for search that forgives "electrica" for "Eléctrica". */
fun searchKey(text: String): String =
    Normalizer.normalize(text, Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "").lowercase()
