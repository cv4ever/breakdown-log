package ao.ceramica.ocorrencias.data

import java.io.File
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * The logbook as a spreadsheet: semicolon-separated UTF-8 with a byte-order mark, which Excel in Portuguese
 * opens straight into columns. Optionally zipped with the photos, named so they sort by date.
 */
object Export {
    private val day = DateTimeFormatter.ofPattern("dd/MM/yyyy")
    private val time = DateTimeFormatter.ofPattern("HH:mm")
    private val stamp = DateTimeFormatter.ofPattern("yyyy-MM-dd_HHmm")

    /** The table's words, in the app's language (ui: exportLabels()). [header] has the 13 column names. */
    data class Labels(val header: List<String>, val open: String, val solved: String, val photosFolder: String, val tableFile: String)

    /** Photo id and file name inside the zip, per entry, for the photos [present] on this phone. */
    fun photoNames(entries: List<Entry>, zone: ZoneId, labels: Labels, present: (String) -> Boolean): Map<String, List<Pair<String, String>>> =
        entries.associate { e ->
            val base = stamp.format(Instant.ofEpochMilli(e.whenMillis).atZone(zone)) + "_" + slug(e.machine ?: e.heading)
            e.id to e.photos.filter(present).mapIndexed { i, id -> id to "${labels.photosFolder}/${base}_${i + 1}.jpg" }
        }

    /** Without [photoNames] the last column counts photos; with them it names the files in the zip. */
    fun csv(entries: List<Entry>, zone: ZoneId, labels: Labels, photoNames: Map<String, List<Pair<String, String>>>? = null): String {
        val rows = entries.map { e ->
            val at = Instant.ofEpochMilli(e.whenMillis).atZone(zone)
            listOf(
                day.format(at), time.format(at), e.sector?.label.orEmpty(), e.machine.orEmpty(), e.type?.label.orEmpty(),
                e.title.orEmpty(), e.fault.orEmpty(), e.fix.orEmpty(), if (e.open) labels.open else labels.solved,
                e.downtime?.toString().orEmpty(), e.createdBy, e.editors.joinToString(", "),
                photoNames?.get(e.id)?.joinToString(", ") { it.second } ?: e.photos.size.takeIf { it > 0 }?.toString().orEmpty(),
            )
        }
        return "\uFEFF" + (listOf(labels.header) + rows).joinToString("\r\n") { row -> row.joinToString(";", transform = ::cell) } + "\r\n"
    }

    /** Writes the zip: the table plus every photo this phone has. Photos not yet downloaded are left out. */
    fun zip(target: File, entries: List<Entry>, zone: ZoneId, labels: Labels, photoFile: (String) -> File) {
        val names = photoNames(entries, zone, labels) { photoFile(it).exists() }
        ZipOutputStream(target.outputStream().buffered()).use { zip ->
            zip.putNextEntry(ZipEntry(labels.tableFile))
            zip.write(csv(entries, zone, labels, names).toByteArray())
            zip.closeEntry()
            for ((id, name) in names.values.flatten()) {
                zip.putNextEntry(ZipEntry(name))
                photoFile(id).inputStream().use { it.copyTo(zip) }
                zip.closeEntry()
            }
        }
    }

    private fun cell(value: String): String =
        if (value.any { it == ';' || it == '"' || it == '\n' || it == '\r' }) "\"" + value.replace("\"", "\"\"") + "\"" else value

    private fun slug(text: String) = searchKey(text).replace(Regex("[^a-z0-9]+"), "-").trim('-').take(30).ifEmpty { "ocorrencia" }
}
