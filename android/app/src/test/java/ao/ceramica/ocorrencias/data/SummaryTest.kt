package ao.ceramica.ocorrencias.data

import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

class SummaryTest {
    private val fab = Templates.CERAMICS.sector("fab")
    private val forno = Templates.CERAMICS.sector("forno")

    @Before
    fun ceramicsLog() = Catalogs.set(Templates.CERAMICS)

    private var n = 0
    private fun row(sector: String?, machine: String?, downtime: Int?, open: Boolean = false) =
        EntryRow("e${n++}", sector, machine, null, null, null, null, 1_000L - n, downtime, open, 0, "Paulo", "")

    @Test
    fun `a machine spelled with other case or accents is one machine, named as in its latest entry`() {
        val s = Summary.of(listOf(row("fab", "Ventilador eléctrico", 10), row("fab", "ventilador electrico ", 20), row("fab", "Feira", 5)))
        assertEquals(listOf(MachineFaults(fab, "Ventilador eléctrico", 2, 30)), s.repeatMachines)
    }

    @Test
    fun `the same name in two sectors is two machines`() {
        val s = Summary.of(listOf(row("fab", "Motor", 0), row("forno", "Motor", 0)))
        assertEquals(emptyList<MachineFaults>(), s.repeatMachines)
    }

    @Test
    fun `most faults first, then longest stop, sectors that stopped longest first`() {
        val s = Summary.of(
            listOf(
                row("forno", "Queimador", 5), row("forno", "Queimador", 5),
                row("fab", "Cortador", 60), row("fab", "Cortador", 60),
                row("fab", "Feira", 1), row("fab", "Feira", 1), row("fab", "Feira", 1, open = true),
                row("estufa", null, 0),
            ),
        )
        assertEquals(listOf("Feira", "Cortador", "Queimador"), s.repeatMachines.map { it.machine })
        assertEquals(listOf(fab to 123, forno to 10), s.downtimeBySector)
        assertEquals(8 to 1, s.total to s.open)
    }
}
