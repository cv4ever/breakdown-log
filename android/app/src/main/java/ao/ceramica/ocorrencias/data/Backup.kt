package ao.ceramica.ocorrencias.data

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * The public app's full backup: one ZIP with `backup.json` (every edit, so the whole history comes back, plus the
 * person's name and the sectors and types) and the photos and recordings as `photos/<id>.jpg` and `audio/<id>.m4a`.
 * Restoring merges by edit id, so restoring the same file twice changes nothing.
 */
@Serializable
data class BackupFile(
    val format: Int = FORMAT,
    val createdAt: Long,
    val owner: String?,
    val catalog: Catalog?,
    val edits: List<BackupEdit>,
) {
    companion object {
        const val FORMAT = 1
    }
}

@Serializable
data class BackupEdit(
    val id: String,
    val entryId: String,
    val batchId: String,
    val field: String,
    val value: JsonElement,
    val author: String,
    val editedAt: Long,
) {
    fun toEdit() = Edit(id, entryId, batchId, field, value, author, editedAt, seq = null, localId = 0)

    companion object {
        fun of(e: Edit) = BackupEdit(e.id, e.entryId, e.batchId, e.field, e.value, e.author, e.editedAt)
    }
}

class BackupFormatException(message: String) : Exception(message)

object Backup {
    private const val JSON = "backup.json"
    const val PHOTOS = "photos/"
    const val AUDIO = "audio/"
    private val json = Json { ignoreUnknownKeys = true }

    /** Writes [file] and each (zip path, file) of [attachments] that exists. */
    fun write(out: OutputStream, file: BackupFile, attachments: List<Pair<String, File>>) {
        ZipOutputStream(out.buffered()).use { zip ->
            zip.putNextEntry(ZipEntry(JSON))
            zip.write(json.encodeToString(file).toByteArray())
            zip.closeEntry()
            for ((path, f) in attachments) {
                if (!f.exists()) continue
                zip.putNextEntry(ZipEntry(path))
                f.inputStream().use { it.copyTo(zip) }
                zip.closeEntry()
            }
        }
    }

    /**
     * Reads a backup. Each photo or recording goes to the file [target] returns for its zip path (null: skip it);
     * files already on the phone are kept. Throws [BackupFormatException] for anything that is not a backup.
     */
    fun read(input: InputStream, target: (String) -> File?): BackupFile {
        var file: BackupFile? = null
        ZipInputStream(input.buffered()).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                val name = entry.name
                when {
                    name == JSON -> file = runCatching { json.decodeFromString<BackupFile>(zip.readBytes().decodeToString()) }
                        .getOrElse { throw BackupFormatException("backup.json unreadable: ${it.message}") }
                    // Only plain file names under the two folders: no paths that could leave the app's folders.
                    (name.startsWith(PHOTOS) || name.startsWith(AUDIO)) && !name.contains("..") && name.count { it == '/' } == 1 -> {
                        val dest = target(name)
                        if (dest != null && !dest.exists()) {
                            val part = File(dest.parentFile, dest.name + ".part")
                            part.outputStream().use { zip.copyTo(it) }
                            if (!part.renameTo(dest)) part.delete()
                        }
                    }
                }
            }
        }
        val result = file ?: throw BackupFormatException("no backup.json")
        if (result.format > BackupFile.FORMAT) throw BackupFormatException("made by a newer app version")
        return result
    }
}
