package ao.ceramica.ocorrencias.speech

import androidx.annotation.StringRes
import ao.ceramica.ocorrencias.R
import ao.ceramica.ocorrencias.data.Catalog
import ao.ceramica.ocorrencias.data.Catalogs
import ao.ceramica.ocorrencias.data.searchKey

/**
 * The "Say" list on the recording screen. Items tick when the live transcript contains words that
 * usually carry them, in Portuguese or English; it is a reminder for the speaker, the model reads the
 * whole recording anyway.
 */
enum class SayItem(@StringRes val label: Int, private val cues: (Catalog) -> Regex) {
    SECTOR(R.string.say_sector, ::sectorCues),
    MACHINE(R.string.say_machine, fixed(
        "maquina|motor|extrusora|prensa|queimador|ventilador|ventoinha|bomba|correia|robo|empurrador|carril|cortador|paletizadora|empilhador|compressor|redutor|tapete|misturador|equipamento|aparelho|elevador|portao|camiao|carrinha|viatura|frigorific|forno|exaustor|quadro" +
            "|machine|pump|belt|fan|conveyor|press|oven|boiler|lift|door|gate|truck|van|vehicle|fridge|freezer|panel|equipment|forklift|hood",
    )),
    FAULT(R.string.say_fault, fixed(
        "avari|partid|partiu|parou|nao (arranca|liga|acende)|fuga|queimad|disparou|entup|gripad|barulho|aquec|empenad|solt|rasg|apagou|erro" +
            "|broke|stopped|won'?t (start|turn on)|leak|burnt|burned|tripped|blocked|jammed|seized|noise|overheat|loose|torn|error|fail",
    )),
    FIX(R.string.say_fix, fixed(
        "troc|substitu|limp|apert|repar|afin|mud|rearm|soldad|endireit|lubrific|reinici|ateste|atest|ajust|resolv" +
            "|replac|clean|tighten|fixed|adjust|reset|weld|straighten|restart|refill|solved|sorted",
    )),
    DOWNTIME(R.string.say_downtime, fixed("minut|hora|hour|parad[oa]|nao parou|segundos|stopped|didn'?t stop|seconds"));

    fun heardIn(transcriptKey: String, catalog: Catalog = Catalogs.current.value) = cues(catalog).containsMatchIn(transcriptKey)

    companion object {
        val forNew = entries.toList()
        val forFix = listOf(FIX, DOWNTIME)

        /** Items of [items] already heard in [transcript], for the ticks. */
        fun heard(items: List<SayItem>, transcript: String, catalog: Catalog = Catalogs.current.value): Set<SayItem> {
            val key = searchKey(transcript)
            return items.filter { it.heardIn(key, catalog) }.toSet()
        }
    }
}

private fun fixed(pattern: String): (Catalog) -> Regex = Regex(pattern).let { r -> { r } }

/**
 * The words of the log's sector names, singular, plus "sector". "Outros" or "other" alone is too common a word
 * to tick the sector.
 */
private fun sectorCues(c: Catalog): Regex {
    val words = c.sectors.flatMap { searchKey(it.label).split(Regex("[^a-z0-9]+")) }
        .filter { it.length >= 4 && it !in setOf("outros", "other", "others") }
        .map { it.removeSuffix("s") }
        .distinct()
    return Regex((words.map(Regex::escape) + "sector").joinToString("|"))
}
