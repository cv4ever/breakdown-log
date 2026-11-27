package ao.ceramica.ocorrencias.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CatalogTest {
    @Test
    fun `a removed sector leaves the tabs but old entries keep its name, and a rename shows on them`() {
        val c = Templates.FACTORY.renameSector("producao", "Linha 1").removeSector("armazem")
        assertEquals(listOf("Linha 1", "Embalagem", "Utilidades", "Outros"), c.sectors.map { it.label })
        assertEquals("Armazém", c.sector("armazem")?.label)
        assertEquals("Linha 1", c.sector("producao")?.label)
        assertNull(c.sector("nunca"))
    }

    @Test
    fun `the last sector cannot be removed, types can all go`() {
        val one = Templates.FLEET.copy(sectors = listOf(Sector("x", "Tudo")))
        assertEquals(one, one.removeSector("x"))
        val none = Templates.FLEET.types.fold(Templates.FLEET) { c, t -> c.removeType(t.id) }
        assertEquals(emptyList<FaultType>(), none.types)
        assertEquals("Pneus", none.type("pneus")?.label)
    }

    @Test
    fun `added names get their own ids and moving up swaps neighbours`() {
        val c = Templates.RESTAURANT.addSector(" Esplanada ").addSector("Esplanada 2")
        val added = c.sectors.takeLast(2)
        assertEquals(listOf("Esplanada", "Esplanada 2"), added.map { it.label })
        assertEquals(2, added.map { it.id }.distinct().size)
        assertEquals(listOf("sala", "cozinha"), c.moveSectorUp("sala").sectors.take(2).map { it.id })
    }

    @Test
    fun `a restore keeps this phone's lists and adds what the backup has that they lack`() {
        val backup = Templates.FACTORY.addSector("Caldeira").removeSector("armazem").renameSector("producao", "Linha velha")
        val here = Templates.FACTORY.renameSector("producao", "Linha 1")
        val merged = here.mergedWith(backup)
        assertEquals(listOf("Linha 1", "Embalagem", "Armazém", "Utilidades", "Outros", "Caldeira"), merged.sectors.map { it.label })
        assertEquals(here.types, merged.types)
        assertEquals(backup, Catalog.EMPTY.mergedWith(backup))
    }
}
