package ao.ceramica.ocorrencias.speech

import android.content.Context
import java.io.File
import java.util.UUID

/** Recordings kept with entries, as `files/audio/<id>.m4a`; raw capture goes to the cache first. */
class AudioFiles(context: Context) {
    private val dir = File(context.filesDir, "audio").apply { mkdirs() }
    private val raw = File(context.cacheDir, "recording").apply { mkdirs() }

    fun file(id: String) = File(dir, "$id.m4a")

    /** Every kept recording, for a backup. */
    fun all(): List<File> = dir.listFiles { f -> f.extension == "m4a" }?.toList().orEmpty()
    fun newPcm(): File = File(raw, "${UUID.randomUUID()}.pcm")
}
