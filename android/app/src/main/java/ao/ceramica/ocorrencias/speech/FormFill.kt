package ao.ceramica.ocorrencias.speech

import ao.ceramica.ocorrencias.data.Catalog
import ao.ceramica.ocorrencias.data.Catalogs
import ao.ceramica.ocorrencias.data.FaultType
import ao.ceramica.ocorrencias.data.Sector
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import ao.ceramica.ocorrencias.data.searchKey
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject

/** What the model heard. Null means it was not said. */
data class Fill(
    val sector: Sector? = null,
    val machine: String? = null,
    val type: FaultType? = null,
    val title: String? = null,
    val fault: String? = null,
    val fix: String? = null,
    val downtime: Int? = null,
    /** "HH:MM" when a time of day was said. */
    val time: String? = null,
    /** 0 today, 1 yesterday, when said. */
    val daysAgo: Int? = null,
)

/**
 * Prompts for Gemma, built from the log's lists in the app's language ("pt" or "en"), and the parsing of its reply.
 * The JSON keys are the same in both languages. Tested against docs/spike.md's clips.
 */
object FormFill {
    private fun quoted(labels: List<String>) = labels.joinToString(", ") { "\"$it\"" }

    private val OTHERS = setOf("outros", "other", "others")

    private fun hasOthers(c: Catalog) = c.sectors.any { searchKey(it.label) in OTHERS }

    fun newEntryPrompt(knownMachines: List<String>, c: Catalog = Catalogs.current.value, lang: String = "pt") = buildString {
        val pt = lang == "pt"
        val sectors = quoted(c.sectors.map { it.label })
        val examples = c.machineExamples.takeIf { it.isNotEmpty() }?.let { " (${if (pt) "ex.:" else "e.g."} ${quoted(it)})" }.orEmpty()
        if (pt) {
            appendLine("És o assistente do livro de ocorrências de ${c.place}.")
            appendLine("Recebes a transcrição de uma gravação em que o responsável da manutenção descreve uma avaria.")
            appendLine("Responde só com um objeto JSON com estas chaves:")
            append("- \"sector\": um destes valores exactos: $sectors; ")
            if (hasOthers(c)) append("\"${c.sectors.first { searchKey(it.label) in OTHERS }.label}\" só se for dito um sítio fora destes sectores; ")
            appendLine("null se não for dito.")
            appendLine("- \"machine\": a máquina ou o equipamento afectado, nome curto$examples. Preenche sempre que se fala de um equipamento.")
            if (c.types.isNotEmpty()) appendLine("- \"type\": um destes valores exactos: ${quoted(c.types.map { it.label })}; null se não for dito nem for claro.")
            appendLine("- \"event\": o que aconteceu, até 8 palavras.")
            appendLine("- \"fault\": a causa da avaria, até 12 palavras; null se não for dita.")
            appendLine("- \"fix\": o que foi feito para resolver, até 15 palavras; null se ainda não está resolvido ou falta a peça.")
            appendLine("- \"downtime_min\": minutos que a máquina esteve parada, inteiro, só se for dita uma duração (\"40 minutos\", \"hora e meia\", \"umas três horas\"). \"Parado desde as dez\" não é uma duração: null.")
            appendLine("- \"time\": hora a que aconteceu, \"HH:MM\", só se for dita; senão null.")
            appendLine("- \"day\": \"ontem\" se aconteceu ontem, \"hoje\" se for dito hoje; senão null.")
            appendLine("Escreve frases curtas em português, sem copiar a transcrição palavra a palavra.")
            append("Usa só o que está na transcrição. Não inventes valores.")
            if (knownMachines.isNotEmpty()) append("\nMáquinas já registadas (usa o mesmo nome se for a mesma): ${knownMachines.joinToString(", ")}.")
        } else {
            appendLine("You are the assistant of the breakdown log of ${c.place}.")
            appendLine("You receive the transcript of a recording in which the person in charge of maintenance describes a breakdown.")
            appendLine("Answer only with a JSON object with these keys:")
            append("- \"sector\": one of these exact values: $sectors; ")
            if (hasOthers(c)) append("\"${c.sectors.first { searchKey(it.label) in OTHERS }.label}\" only for a place outside these sectors; ")
            appendLine("null if not said.")
            appendLine("- \"machine\": the machine or equipment affected, short name$examples. Fill it whenever a piece of equipment is mentioned.")
            if (c.types.isNotEmpty()) appendLine("- \"type\": one of these exact values: ${quoted(c.types.map { it.label })}; null if not said or not clear.")
            appendLine("- \"event\": what happened, up to 8 words.")
            appendLine("- \"fault\": the cause of the breakdown, up to 12 words; null if not said.")
            appendLine("- \"fix\": what was done to fix it, up to 15 words; null if not fixed yet or a part is missing.")
            appendLine("- \"downtime_min\": minutes the machine was stopped, integer, only if a duration is said (\"40 minutes\", \"an hour and a half\", \"about three hours\"). \"Stopped since ten\" is not a duration: null.")
            appendLine("- \"time\": time it happened, \"HH:MM\", only if said; otherwise null.")
            appendLine("- \"day\": \"yesterday\" if it happened yesterday, \"today\" if today is said; otherwise null.")
            appendLine("Write short sentences in English, without copying the transcript word for word.")
            append("Use only what is in the transcript. Do not invent values.")
            if (knownMachines.isNotEmpty()) append("\nMachines already recorded (use the same name if it is the same one): ${knownMachines.joinToString(", ")}.")
        }
    }

    fun fixPrompt(machine: String?, fault: String?, c: Catalog = Catalogs.current.value, lang: String = "pt") = if (lang == "pt") """
        És o assistente do livro de ocorrências de ${c.place}.
        Uma avaria ficou em aberto: máquina "${machine ?: "não indicada"}", avaria "${fault ?: "não indicada"}".
        Recebes a transcrição de uma gravação em que o responsável da manutenção diz como a resolveu.
        Responde só com um objeto JSON com estas chaves:
        - "fix": o que foi feito para resolver, até 15 palavras; null se não foi resolvida.
        - "fault": a causa encontrada, até 12 palavras, só se for dita; senão null.
        - "downtime_min": minutos que a máquina esteve parada, inteiro, só se for dita uma duração; senão null.
        Escreve frases curtas em português. Usa só o que está na transcrição. Não inventes valores.
    """.trimIndent() else """
        You are the assistant of the breakdown log of ${c.place}.
        A breakdown is still open: machine "${machine ?: "not given"}", fault "${fault ?: "not given"}".
        You receive the transcript of a recording in which the person in charge of maintenance says how it was fixed.
        Answer only with a JSON object with these keys:
        - "fix": what was done to fix it, up to 15 words; null if it was not fixed.
        - "fault": the cause found, up to 12 words, only if said; otherwise null.
        - "downtime_min": minutes the machine was stopped, integer, only if a duration is said; otherwise null.
        Write short sentences in English. Use only what is in the transcript. Do not invent values.
    """.trimIndent()

    private val json = Json { isLenient = true }

    /** Reads the model's reply; anything unparseable or out of range becomes null. */
    fun parse(reply: String, c: Catalog = Catalogs.current.value): Fill? {
        val text = reply.substringAfter("{", "").substringBeforeLast("}", "")
        if (text.isEmpty()) return null
        val obj = runCatching { json.parseToJsonElement("{$text}").jsonObject }.getOrNull() ?: return null
        fun str(key: String) = (obj[key] as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() && it.lowercase() != "null" }
        return Fill(
            sector = str("sector")?.let { s -> c.sectors.firstOrNull { searchKey(it.label) == searchKey(s) } },
            machine = str("machine"),
            type = str("type")?.let { parseType(it, c.types) },
            title = str("event"),
            fault = str("fault"),
            fix = str("fix"),
            downtime = minutes(obj["downtime_min"] as? JsonPrimitive)?.takeIf { it in 0..10_000 },
            time = str("time")?.takeIf { Regex("([01]?\\d|2[0-3]):[0-5]\\d").matches(it) }?.padStart(5, '0'),
            daysAgo = when (str("day")?.lowercase()) { "hoje", "today" -> 0; "ontem", "yesterday" -> 1; else -> null },
        )
    }

    /**
     * Drops a downtime the speaker did not say: the model sometimes turns "parado desde as dez" ("stopped since
     * ten") into a number. A duration needs minutes or hours in the words.
     */
    fun checkedAgainst(fill: Fill, transcript: String): Fill {
        val saidDuration = Regex("minut|\\bmin\\b|hora|hour|\\bhrs?\\b|\\d+\\s*h\\b|nao parou|didn'?t stop|did not stop").containsMatchIn(searchKey(transcript))
        return if (saidDuration) fill else fill.copy(downtime = null)
    }

    /** The exact name, or the one type sharing its first three letters: "Elétrica" is "Eléctrica". */
    private fun parseType(s: String, types: List<FaultType>): FaultType? {
        val key = searchKey(s)
        types.firstOrNull { searchKey(it.label) == key }?.let { return it }
        return types.filter { key.length >= 3 && searchKey(it.label).startsWith(key.take(3)) }.singleOrNull()
    }

    /** 45, "45", "3 horas", "1,5 h" and "90 minutos" all become minutes. */
    private fun minutes(p: JsonPrimitive?): Int? {
        if (p == null) return null
        p.intOrNull?.let { return it }
        val text = p.contentOrNull?.lowercase() ?: return null
        val n = Regex("\\d+(?:[.,]\\d+)?").find(text)?.value?.replace(',', '.')?.toDoubleOrNull() ?: return null
        return (if (Regex("\\bh\\b|hora|hour|\\bhrs?\\b").containsMatchIn(text)) n * 60 else n).toInt()
    }
}
