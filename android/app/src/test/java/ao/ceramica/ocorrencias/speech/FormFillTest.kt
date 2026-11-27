package ao.ceramica.ocorrencias.speech

import ao.ceramica.ocorrencias.data.Catalogs
import ao.ceramica.ocorrencias.data.Templates
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class FormFillTest {
    private val ceramics = Templates.CERAMICS

    @Before
    fun ceramicsLog() = Catalogs.set(ceramics)

    @Test
    fun `another log's own names are read, and its prompt offers them`() {
        val building = Templates.BUILDING
        val f = FormFill.parse("""{"sector":"cobertura","type":"Climatizaçao"}""", building)!!
        assertEquals(building.sector("cobertura"), f.sector)
        assertEquals(building.type("clima"), f.type)
        val prompt = FormFill.newEntryPrompt(emptyList(), building)
        assertTrue(prompt.contains("\"Canalização\", \"Eléctrica\", \"Climatização\", \"Construção\""))
        assertFalse(prompt.contains("cerâmica"))
    }

    @Test
    fun `a log without fault types never asks for one`() {
        val noTypes = Templates.BUILDING.copy(types = emptyList())
        assertFalse(FormFill.newEntryPrompt(emptyList(), noTypes).contains("\"type\""))
        assertNull(FormFill.parse("""{"type":"Eléctrica"}""", noTypes)!!.type)
    }

    @Test
    fun `reads the fenced JSON Gemma returns on the CPU backend`() {
        val reply = """
            ```json
            { "sector": "Entrada forno", "machine": "carril de entrada", "type": "Mecânica", "event": "Vagona descarrilou.",
              "fault": "Carril empenado.", "fix": "Carril endireitado.", "downtime_min": 120, "time": "8:30", "day": "ontem" }
            ```
        """.trimIndent()
        assertEquals(
            Fill(ceramics.sector("entrada"), "carril de entrada", ceramics.type("mec"), "Vagona descarrilou.", "Carril empenado.", "Carril endireitado.", 120, "08:30", 1),
            FormFill.parse(reply),
        )
    }

    @Test
    fun `unknown values and wrong types become null instead of wrong fields`() {
        val f = FormFill.parse("""{"sector":"Armazém","type":"Hidráulica","downtime_min":"noventa","fix":null,"time":"25:00","machine":"null"}""")!!
        assertEquals(Fill(), f)
    }

    @Test
    fun `accepts the spelling Elétrica and a downtime written as text digits`() {
        val f = FormFill.parse("""{"type":"Elétrica","downtime_min":"45"}""")!!
        assertEquals(ceramics.type("ele"), f.type)
        assertEquals(45, f.downtime)
    }

    @Test
    fun `downtime written with units becomes minutes`() {
        assertEquals(180, FormFill.parse("""{"downtime_min":"3 horas"}""")!!.downtime)
        assertEquals(90, FormFill.parse("""{"downtime_min":"1,5 h"}""")!!.downtime)
        assertEquals(40, FormFill.parse("""{"downtime_min":"40 minutos"}""")!!.downtime)
    }

    @Test
    fun `a downtime the speaker never said is dropped`() {
        val fill = Fill(downtime = 2)
        assertNull(FormFill.checkedAgainst(fill, "O ventilador está parado desde as 10.").downtime)
        assertEquals(2, FormFill.checkedAgainst(fill, "Parou dois minutos.").downtime)
    }

    @Test
    fun `a reply without an object is no fill`() {
        assertNull(FormFill.parse("Não consigo ajudar com isso."))
    }

    @Test
    fun `the spoken checklist ticks on the usual words, accents ignored`() {
        val heard = SayItem.heard(SayItem.forNew, "Na Fabricação a extrusora parou, partiu a correia. Trocámos a correia, quarenta minutos parada.")
        assertEquals(SayItem.forNew.toSet(), heard)
        assertEquals(setOf(SayItem.FIX), SayItem.heard(SayItem.forFix, "Limpei o eléctrodo"))
    }
}
