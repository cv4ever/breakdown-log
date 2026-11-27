package ao.ceramica.ocorrencias.data

import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FoldTest {
    private var local = 0L
    private val entry = "e1"

    private fun edit(field: String, value: JsonElement, batch: String, author: String = "Paulo", at: Long = 0, seq: Long? = null) =
        Edit("id${++local}", entry, batch, field, value, author, at, seq, local)

    private fun s(v: String) = JsonPrimitive(v)

    @Test
    fun `the edit that reached the server last wins, different fields merge`() {
        val edits = listOf(
            edit(Fields.FAULT, s("Queimador apagou"), "b1", seq = 1),
            edit(Fields.FIX, s("Paulo: eléctrodo limpo"), "b2", "Paulo", at = 10, seq = 3),
            edit(Fields.FIX, s("Mário: eléctrodo trocado"), "b3", "Mário", at = 20, seq = 2),
            edit(Fields.MACHINE, s("Queimador 3"), "b3", "Mário", at = 20, seq = 2),
        )
        val e = fold(edits.shuffled())
        assertEquals("Paulo: eléctrodo limpo", e.fix)
        assertEquals("Queimador 3", e.machine)
        assertEquals("Queimador apagou", e.fault)
    }

    @Test
    fun `unsent edits count as newest, in the order they were made`() {
        val edits = listOf(
            edit(Fields.FIX, s("first local"), "b2"),
            edit(Fields.FIX, s("from server"), "b1", seq = 7),
            edit(Fields.FIX, s("second local"), "b3"),
        )
        assertEquals("second local", fold(edits).fix)
        assertTrue(fold(edits).pending)
    }

    @Test
    fun `null clears a field, blank is treated as empty, open defaults to true`() {
        val e = fold(listOf(edit(Fields.TITLE, s("x"), "b1", seq = 1), edit(Fields.TITLE, JsonNull, "b2", seq = 2), edit(Fields.MACHINE, s("  "), "b2", seq = 2)))
        assertNull(e.title)
        assertNull(e.machine)
        assertTrue(e.open)
    }

    @Test
    fun `photos follow add and remove edits in the order first added`() {
        val e = fold(listOf(
            edit(Fields.photo("a"), JsonPrimitive(true), "b1", at = 1, seq = 1),
            edit(Fields.photo("b"), JsonPrimitive(true), "b1", at = 2, seq = 2),
            edit(Fields.photo("a"), JsonPrimitive(false), "b2", at = 3, seq = 3),
            edit(Fields.photo("c"), JsonPrimitive(true), "b2", at = 3, seq = 4),
        ))
        assertEquals(listOf("b", "c"), e.photos)
    }

    @Test
    fun `a deleted entry stays deleted until a later edit restores it`() {
        val created = edit(Fields.FAULT, s("Queimador apagou"), "b1", seq = 1)
        assertFalse(fold(listOf(created)).deleted)
        val deleted = edit(Fields.DELETED, JsonPrimitive(true), "b2", "Mário", at = 50, seq = 2)
        assertEquals(Deletion("Mário", 50), fold(listOf(created, deleted)).deletion)
        val restored = edit(Fields.DELETED, JsonPrimitive(false), "b3", "Paulo", at = 90, seq = 3)
        assertFalse(fold(listOf(created, deleted, restored)).deleted)
        assertEquals(
            listOf(EventKind.DELETED to "Mário", EventKind.RESTORED to "Paulo"),
            timeline(listOf(created, deleted, restored)).map { it.kind to it.author }.drop(1),
        )
    }

    @Test
    fun `fields from a newer app version are ignored`() {
        val edits = listOf(edit(Fields.FAULT, s("x"), "b1", seq = 1), edit("partNumber", s("6204"), "b2", seq = 2))
        assertEquals("x", fold(edits).fault)
        assertEquals(listOf(TimelineEvent(0, EventKind.FAULT, author = "Paulo")), timeline(edits))
    }

    @Test
    fun `timeline shows creation, solution and later edits with authors`() {
        val edits = listOf(
            edit(Fields.TITLE, s("Fieira entupida"), "b1", "Paulo", at = 1_000, seq = 1),
            edit(Fields.WHEN, s("1970-01-01T00:00:01Z"), "b1", "Paulo", at = 1_000, seq = 2),
            edit(Fields.DOWNTIME, JsonPrimitive(45), "b2", "Mário", at = 5_000_000, seq = 3),
            edit(Fields.FIX, s("Fieira limpa"), "b3", "João", at = 9_000_000, seq = 4),
            edit(Fields.OPEN, JsonPrimitive(false), "b3", "João", at = 9_000_000, seq = 5),
        )
        val t = timeline(edits)
        assertEquals(
            listOf(
                TimelineEvent(1_000, EventKind.FAULT, author = "Paulo", heading = "Fieira entupida"),
                TimelineEvent(1_000 + 45 * 60_000, EventKind.BACK, minutes = 45),
                TimelineEvent(5_000_000, EventKind.EDIT, author = "Mário", fields = listOf(Fields.DOWNTIME)),
                TimelineEvent(9_000_000, EventKind.SOLVED, author = "João"),
            ),
            t,
        )
        val e = fold(edits)
        assertFalse(e.open)
        assertEquals("Paulo", e.createdBy)
        assertEquals(listOf("Mário", "João"), e.editors)
    }

    @Test
    fun `search key ignores accents and case`() {
        assertEquals("electrica saida forno", searchKey("Eléctrica Saída Forno"))
    }
}
