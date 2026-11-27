package ao.ceramica.ocorrencias.ui

import ao.ceramica.ocorrencias.L10n
import ao.ceramica.ocorrencias.R
import ao.ceramica.ocorrencias.data.Fields
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.time.temporal.ChronoUnit

private val zone get() = ZoneId.systemDefault()
private fun pattern(p: String) = DateTimeFormatter.ofPattern(p, L10n.locale)
private val time = DateTimeFormatter.ofPattern("HH:mm")

fun localDate(millis: Long): LocalDate = Instant.ofEpochMilli(millis).atZone(zone).toLocalDate()
fun daysBack(millis: Long) = ChronoUnit.DAYS.between(localDate(millis), LocalDate.now(zone)).toInt()
fun hhmm(millis: Long): String = time.format(Instant.ofEpochMilli(millis).atZone(zone))

/** "segunda-feira, 23 de novembro" / "Monday 23 November". */
fun longDate(date: LocalDate): String = pattern(L10n.s(R.string.date_long_pattern)).format(date)
fun longDate(millis: Long): String = longDate(localDate(millis))
fun shortDay(date: LocalDate): String = pattern("EEE d").format(date).replace(".", "")

/** "23 nov 2026". */
fun shortDate(millis: Long): String = pattern("d MMM yyyy").format(Instant.ofEpochMilli(millis).atZone(zone)).replace(".", "")

fun dayLabel(millis: Long) = when (daysBack(millis)) {
    0 -> L10n.s(R.string.today)
    1 -> L10n.s(R.string.yesterday)
    else -> longDate(millis)
}

fun yearMonth(millis: Long): YearMonth = YearMonth.from(Instant.ofEpochMilli(millis).atZone(zone))

/** "Novembro", with the year when it is not this year's: "Dezembro de 2025". */
fun monthLabel(month: YearMonth, now: YearMonth = YearMonth.now(zone)): String {
    val name = month.month.getDisplayName(TextStyle.FULL_STANDALONE, L10n.locale).replaceFirstChar { it.uppercase() }
    return if (month.year == now.year) name else L10n.s(R.string.month_with_year, name, month.year)
}

/** "agora mesmo", "há 5 min", "há 2 h 10 min", "há 3 dias" (and the English). */
fun ago(millis: Long, now: Long = System.currentTimeMillis()): String {
    val m = (maxOf(0L, (now - millis) / 60_000)).toInt()
    if (m < 1) return L10n.s(R.string.ago_now)
    if (m < 60) return L10n.s(R.string.ago_minutes, m)
    val h = m / 60
    if (h < 24) return if (h < 6 && m % 60 != 0) L10n.s(R.string.ago_hours_minutes, h, m % 60) else L10n.s(R.string.ago_hours, h)
    val days = Math.round(h / 24.0).toInt()
    return L10n.p(R.plurals.ago_days, days, days)
}

/** Timeline stamp: the time alone today, the day otherwise. */
fun stamp(millis: Long) = if (daysBack(millis) == 0) hhmm(millis) else "${shortDay(localDate(millis))}, ${hhmm(millis)}"

/** A field's name in the timeline's "edited:" lines. */
fun fieldLabel(field: String): String = L10n.s(
    when (field) {
        Fields.SECTOR -> R.string.field_sector
        Fields.MACHINE -> R.string.field_machine
        Fields.TYPE -> R.string.field_type
        Fields.TITLE -> R.string.field_title
        Fields.FAULT -> R.string.field_fault
        Fields.FIX -> R.string.field_fix
        Fields.WHEN -> R.string.field_when
        Fields.DOWNTIME -> R.string.field_downtime
        Fields.OPEN -> R.string.field_status
        Fields.RECORDING -> R.string.field_recording
        Fields.FIX_RECORDING -> R.string.field_fix_recording
        Fields.DELETED -> R.string.field_deleted
        else -> R.string.field_photos
    },
)

/** The spreadsheet's words in the app's language. */
fun exportLabels() = ao.ceramica.ocorrencias.data.Export.Labels(
    header = listOf(
        R.string.col_date, R.string.col_time, R.string.field_sector, R.string.field_machine, R.string.field_type, R.string.field_title,
        R.string.field_fault, R.string.field_fix, R.string.field_status, R.string.col_downtime, R.string.col_created_by,
        R.string.col_edited_by, R.string.field_photos,
    ).map { L10n.s(it) },
    open = L10n.s(R.string.status_open), solved = L10n.s(R.string.status_solved),
    photosFolder = L10n.s(R.string.export_photos_folder), tableFile = L10n.s(R.string.export_table_file),
)
