package ao.ceramica.ocorrencias.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId
import java.time.ZoneOffset

class ExportTest {
    @org.junit.Before
    fun ceramicsLog() = Catalogs.set(Templates.CERAMICS)

    private val zone: ZoneId = ZoneOffset.ofHours(1) // Luanda
    private val labels = Export.Labels(
        listOf("Data", "Hora", "Sector", "Máquina", "Tipo", "Evento", "Avaria", "Solução", "Estado", "Tempo parado (min)", "Registado por", "Editado por", "Fotografias"),
        open = "Em aberto", solved = "Resolvida", photosFolder = "fotografias", tableFile = "ocorrencias.csv",
    )

    private fun entry(fault: String, photos: List<String> = emptyList()) = Entry(
        id = "e1", sectorId = "forno", machine = "Queimador 3", typeId = "ele", title = "Sem chama", fault = fault,
        fix = null, whenMillis = 1_763_650_800_000, downtime = 45, open = true, photos = photos, recording = null,
        fixRecording = null, createdBy = "Paulo", createdAt = 0, updatedAt = 0, editors = listOf("Mário"), pending = false, deletion = null,
    )

    @Test
    fun `excel reads it - BOM, semicolons, quoted text with separators and line breaks`() {
        val csv = Export.csv(listOf(entry("Contactor; queimado\ne \"fumo\"")), zone, labels)
        assertTrue(csv.startsWith("\uFEFFData;Hora;Sector;Máquina;"))
        assertTrue(csv.endsWith("\r\n20/11/2025;16:00;Forno;Queimador 3;Eléctrica;Sem chama;\"Contactor; queimado\ne \"\"fumo\"\"\";;Em aberto;45;Paulo;Mário;\r\n"))
    }

    @Test
    fun `photos in the zip are named by date and machine, missing ones left out`() {
        val names = Export.photoNames(listOf(entry("x", listOf("a", "b", "c"))), zone, labels) { it != "b" }
        assertEquals(listOf("a" to "fotografias/2025-11-20_1600_queimador-3_1.jpg", "c" to "fotografias/2025-11-20_1600_queimador-3_2.jpg"), names["e1"])
    }
}
