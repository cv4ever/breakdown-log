package ao.ceramica.ocorrencias.data

import android.content.Context
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.UUID

/** A tab of the log. Entries store only [id], so a rename shows on old entries too. */
@Serializable
data class Sector(val id: String, val label: String) {
    companion object {
        fun of(id: String?): Sector? = Catalogs.current.value.sector(id)
    }
}

@Serializable
data class FaultType(val id: String, val label: String) {
    companion object {
        fun of(id: String?): FaultType? = Catalogs.current.value.type(id)
    }
}

/**
 * What a log is about: its sectors and fault types, and a few words for the voice model. The family build
 * uses Paulo's fixed lists; in the public build the person starts from a template and edits them.
 */
@Serializable
data class Catalog(
    /** The template's name on the first-open picker, e.g. "Fábrica". */
    val name: String,
    /** Where the log is kept, for the voice model: "uma fábrica de cerâmica". */
    val place: String,
    val sectors: List<Sector>,
    val types: List<FaultType>,
    /** Equipment names the voice model gets as examples of a machine. */
    val machineExamples: List<String> = emptyList(),
    /** Taken off the lists but still named on the entries that use them. */
    val retiredSectors: List<Sector> = emptyList(),
    val retiredTypes: List<FaultType> = emptyList(),
) {
    fun sector(id: String?) = sectors.firstOrNull { it.id == id } ?: retiredSectors.firstOrNull { it.id == id }
    fun type(id: String?) = types.firstOrNull { it.id == id } ?: retiredTypes.firstOrNull { it.id == id }

    /** Every type an entry may carry, current ones first. */
    val allTypes get() = types + retiredTypes

    fun addSector(label: String) = copy(sectors = sectors + Sector(newId("s"), label.trim()))
    fun renameSector(id: String, label: String) = copy(sectors = sectors.map { if (it.id == id) it.copy(label = label.trim()) else it })
    fun moveSectorUp(id: String) = copy(sectors = sectors.movedUp { it.id == id })

    /** The last sector stays: a new entry needs one. */
    fun removeSector(id: String): Catalog {
        val gone = sectors.firstOrNull { it.id == id } ?: return this
        if (sectors.size == 1) return this
        return copy(sectors = sectors - gone, retiredSectors = retiredSectors + gone)
    }

    fun addType(label: String) = copy(types = types + FaultType(newId("t"), label.trim()))
    fun renameType(id: String, label: String) = copy(types = types.map { if (it.id == id) it.copy(label = label.trim()) else it })
    fun moveTypeUp(id: String) = copy(types = types.movedUp { it.id == id })

    fun removeType(id: String): Catalog {
        val gone = types.firstOrNull { it.id == id } ?: return this
        return copy(types = types - gone, retiredTypes = retiredTypes + gone)
    }

    /**
     * After a restore: a phone with no lists yet takes the backup's. Otherwise this phone's lists stay as they are
     * and the backup adds what they lack, by id: its current sectors and types as current, its retired ones as
     * retired, so every restored entry keeps its names.
     */
    fun mergedWith(backup: Catalog): Catalog {
        if (sectors.isEmpty()) return backup
        val sectorIds = (sectors + retiredSectors).map { it.id }.toSet()
        val typeIds = (types + retiredTypes).map { it.id }.toSet()
        return copy(
            sectors = sectors + backup.sectors.filter { it.id !in sectorIds },
            retiredSectors = retiredSectors + backup.retiredSectors.filter { it.id !in sectorIds },
            types = types + backup.types.filter { it.id !in typeIds },
            retiredTypes = retiredTypes + backup.retiredTypes.filter { it.id !in typeIds },
        )
    }

    companion object {
        val EMPTY = Catalog("", "", emptyList(), emptyList())

        private fun newId(prefix: String) = prefix + UUID.randomUUID().toString().take(8)

        private fun <T> List<T>.movedUp(match: (T) -> Boolean): List<T> {
            val i = indexOfFirst(match)
            if (i <= 0) return this
            return toMutableList().apply { add(i - 1, removeAt(i)) }
        }
    }
}

/** This process's lists. Set at start by the edition, then by the editor in the public build. */
object Catalogs {
    private val state = MutableStateFlow(Catalog.EMPTY)
    val current: StateFlow<Catalog> = state.asStateFlow()

    fun set(catalog: Catalog) {
        state.value = catalog
    }
}

/** The lists a person edits (public build), kept in app preferences as JSON. Loading also sets [Catalogs]. */
class CatalogStore(context: Context) {
    private val prefs = context.getSharedPreferences("catalog", Context.MODE_PRIVATE)

    init {
        prefs.getString(KEY, null)?.let { runCatching { Json.decodeFromString<Catalog>(it) }.getOrNull() }?.let(Catalogs::set)
    }

    fun save(catalog: Catalog) {
        prefs.edit().putString(KEY, Json.encodeToString(catalog)).apply()
        Catalogs.set(catalog)
    }

    private companion object {
        const val KEY = "catalog"
    }
}
