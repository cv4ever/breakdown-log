package ao.ceramica.ocorrencias.data

/** A machine is its sector and its name, ignoring case and accents: "Cortador" and "cortador" are one machine. */
data class MachineKey(val sector: String?, val name: String) {
    companion object {
        fun of(sector: String?, machine: String) = MachineKey(sector, searchKey(machine.trim()))
        fun of(e: EntryRow) = e.machine?.let { of(e.sector, it) }
    }
}

/** [machine] is spelled as in its latest entry. */
data class MachineFaults(val sector: Sector?, val machine: String, val faults: Int, val downtime: Int)

/** Totals for a set of entries: a month on the list, or one machine's history. */
data class Summary(
    val total: Int,
    val open: Int,
    val downtime: Int,
    /** Sectors that stopped, longest first. */
    val downtimeBySector: List<Pair<Sector?, Int>>,
    /** Machines that broke more than once, most faults first. */
    val repeatMachines: List<MachineFaults>,
) {
    val done get() = total - open

    companion object {
        /** [entries] newest first, as the list shows them. */
        fun of(entries: List<EntryRow>, machines: Int = 3): Summary {
            val bySector = entries.groupBy { it.sector }.map { (s, list) -> Sector.of(s) to list.sumOf { it.downtime ?: 0 } }
                .filter { it.second > 0 }.sortedByDescending { it.second }
            val repeat = entries.filter { it.machine != null }.groupBy { MachineKey.of(it)!! }.values
                .filter { it.size > 1 }
                .map { list -> MachineFaults(Sector.of(list.first().sector), list.first().machine!!, list.size, list.sumOf { it.downtime ?: 0 }) }
                .sortedWith(compareByDescending<MachineFaults> { it.faults }.thenByDescending { it.downtime })
                .take(machines)
            return Summary(entries.size, entries.count { it.open }, entries.sumOf { it.downtime ?: 0 }, bySector, repeat)
        }
    }
}
