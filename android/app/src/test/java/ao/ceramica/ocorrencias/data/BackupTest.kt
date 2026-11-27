package ao.ceramica.ocorrencias.data

import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class BackupTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private val file = BackupFile(
        createdAt = 1, owner = "Carlos", catalog = Templates.FACTORY,
        edits = listOf(
            BackupEdit("e1", "a", "b1", Fields.FAULT, JsonPrimitive("Correia rasgada"), "Carlos", 10),
            BackupEdit("e2", "a", "b1", Fields.photo("p1"), JsonPrimitive(true), "Carlos", 10),
        ),
    )

    @Test
    fun `a backup comes back whole - edits, name, lists and photos`() {
        val photo = tmp.newFile("p1.jpg").apply { writeBytes(byteArrayOf(1, 2, 3)) }
        val out = ByteArrayOutputStream()
        Backup.write(out, file, listOf(Backup.PHOTOS + "p1.jpg" to photo, Backup.PHOTOS + "gone.jpg" to File(tmp.root, "gone.jpg")))

        val restoreDir = tmp.newFolder("restore")
        val read = Backup.read(ByteArrayInputStream(out.toByteArray())) { File(restoreDir, it.substringAfter('/')) }

        assertEquals(file, read)
        assertTrue(File(restoreDir, "p1.jpg").readBytes().contentEquals(byteArrayOf(1, 2, 3)))
        assertFalse(File(restoreDir, "gone.jpg").exists())
    }

    @Test
    fun `entries that try to leave the photo folder are skipped`() {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            zip.putNextEntry(ZipEntry("backup.json"))
            zip.write("""{"createdAt":1,"owner":null,"catalog":null,"edits":[]}""".toByteArray())
            zip.putNextEntry(ZipEntry("photos/../../evil.jpg"))
            zip.write(byteArrayOf(9))
        }
        val asked = mutableListOf<String>()
        Backup.read(ByteArrayInputStream(out.toByteArray())) { asked += it; null }
        assertEquals(emptyList<String>(), asked)
    }

    @Test
    fun `an export table or a newer backup is refused, not half restored`() {
        val csv = ByteArrayOutputStream().also { ZipOutputStream(it).use { zip -> zip.putNextEntry(ZipEntry("ocorrencias.csv")); zip.write(1) } }
        assertThrows(BackupFormatException::class.java) { Backup.read(ByteArrayInputStream(csv.toByteArray())) { null } }

        val newer = ByteArrayOutputStream().also { Backup.write(it, file.copy(format = BackupFile.FORMAT + 1), emptyList()) }
        assertThrows(BackupFormatException::class.java) { Backup.read(ByteArrayInputStream(newer.toByteArray())) { null } }
    }
}
