package ai.aquila.celular

import java.time.DateTimeException
import java.time.DayOfWeek
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

enum class Part(val defaultHour: Int) { DAWN(5), MORNING(9), AFTERNOON(15), NIGHT(20) }

/** O que a frase diz sobre quando. [rest] é o texto sem essas partes. */
class When(
    val duration: Duration?,
    val time: LocalTime?,
    /** "às 8", sem dizer se é da manhã ou da noite */
    val ambiguous: Boolean,
    val date: LocalDate?,
    val days: Set<DayOfWeek>,
    val part: Part?,
    val rest: String,
)

/** Lê datas, horas e durações em português e inglês. */
class WhenParser(private val original: String, private val now: LocalDateTime) {
    // as buscas usam mask.toString(): um resultado lido depois de hide() não pode mudar
    private val mask = StringBuilder(fold(original))

    fun parse(alarm: Boolean = false, timer: Boolean = false): When {
        val duration = duration(timer)
        val days = days()
        var part: Part? = null
        var date = date()
        TONIGHT.find(mask.toString())?.let { hide(it); part = Part.NIGHT; date = date ?: now.toLocalDate() }
        val clock = if (duration == null) clock(alarm) else null
        LOOSE_PART.find(mask.toString())?.let { hide(it); part = partOf(it.value) }
        val period = clock?.part ?: part
        val time = clock?.let { at(it.hour, it.minute, period) }
        return When(
            duration, time,
            ambiguous = clock != null && period == null && !clock.exact && clock.hour in 1..11,
            date, days, period, rest(),
        )
    }

    private fun hide(m: MatchResult) { for (i in m.range) mask[i] = HIDDEN }

    private fun rest() = buildString {
        for (i in original.indices) if (mask[i] == HIDDEN) { if (lastOrNull() != ' ') append(' ') } else append(original[i])
    }.replace(Regex("\\s+"), " ").trim()

    private fun duration(timer: Boolean): Duration? {
        val m = (if (timer) DURATION else DURATION_FROM_NOW).find(mask.toString()) ?: return null
        val g = m.groupValues
        val seconds = if (g[1].isNotEmpty()) 1800L else {
            val unit = unit(g[3])
            val amount = (number(g[2]) ?: 1).toLong()
            amount * unit + when {
                g[4].isNotEmpty() -> unit / 2
                g[5].isNotEmpty() -> number(g[5])!! * unit(g[6])
                g[7].isNotEmpty() -> number(g[7])!! * unit / 60
                else -> 0
            }
        }
        if (seconds <= 0) return null
        hide(m)
        return Duration.ofSeconds(seconds)
    }

    private fun unit(word: String): Long = when {
        word.startsWith("s") && !word.startsWith("sem") -> 1L
        word.startsWith("m") -> 60L
        word.startsWith("h") -> 3600L
        word.startsWith("d") -> 86400L
        else -> 604800L
    }

    private fun days(): Set<DayOfWeek> {
        val all = DayOfWeek.entries
        EVERY_DAY.find(mask.toString())?.let { hide(it); return all.toSet() }
        WORK_DAYS.find(mask.toString())?.let { hide(it); return all.take(5).toSet() }
        WEEKENDS.find(mask.toString())?.let { hide(it); return all.drop(5).toSet() }
        EVERY_WEEKDAY.find(mask.toString())?.let { m ->
            hide(m)
            return Regex(WEEKDAY).findAll(m.value).map { weekday(it.value) }.toSet()
        }
        return emptySet()
    }

    private fun date(): LocalDate? {
        val today = now.toLocalDate()
        RELATIVE_DAY.find(mask.toString())?.let { m ->
            hide(m)
            return today.plusDays(when (m.groupValues[1]) {
                "hoje", "today" -> 0L
                "amanha", "tomorrow" -> 1L
                else -> 2L
            })
        }
        MONTH_DAY.find(mask.toString())?.let { m ->
            val day = m.groupValues[1].toInt()
            val month = m.groupValues[2].toIntOrNull() ?: MONTHS.indexOf(m.groupValues[3]).takeIf { it >= 0 }?.plus(1)
            for (i in 0L..48L) {
                val base = today.withDayOfMonth(1).plusMonths(i)
                if (month != null && base.monthValue != month) continue
                val found = try { base.withDayOfMonth(day) } catch (_: DateTimeException) { continue }
                if (found >= today) { hide(m); return found }
            }
        }
        ON_WEEKDAY.find(mask.toString())?.let { m ->
            hide(m)
            val target = weekday(Regex(WEEKDAY).find(m.value)!!.value)
            // no próprio dia, "na sexta" quer dizer a da semana que vem
            return generateSequence(today.plusDays(1)) { it.plusDays(1) }.first { it.dayOfWeek == target }
        }
        return null
    }

    private fun weekday(word: String): DayOfWeek =
        DayOfWeek.of((WEEKDAYS.indexOfFirst { word.startsWith(it) } % 7) + 1)

    private class Clock(val hour: Int, val minute: Int, val part: Part?, val exact: Boolean)

    private fun clock(alarm: Boolean): Clock? {
        NOON.find(mask.toString())?.let { m ->
            hide(m)
            val noon = m.groupValues[1].let { it.startsWith("meio") || it == "noon" }
            return Clock(if (noon) 12 else 0, minutes(m.groupValues[2]), null, true)
        }
        PAST_TO.find(mask.toString())?.let { m ->
            val hour = number(m.groupValues[2])
            if (hour != null && hour in 1..12) {
                hide(m)
                val part = m.groupValues[3].takeIf { it.isNotEmpty() }?.let(::partOf)
                return when (m.groupValues[1]) {
                    "half past" -> Clock(hour, 30, part, false)
                    "quarter past" -> Clock(hour, 15, part, false)
                    else -> Clock(if (hour == 1) 12 else hour - 1, 45, part, false)
                }
            }
        }
        // a hora mais explícita ganha: em "pagar as 3 contas às 10", vale "às 10"
        val best = CLOCK.findAll(mask.toString()).mapNotNull { m -> read(m, alarm) }.minByOrNull { it.first } ?: return null
        hide(best.second)
        return best.third
    }

    private fun read(m: MatchResult, alarm: Boolean): Triple<Int, MatchResult, Clock>? {
        val (anchor, hourText, colon, mark, eMin, bareMin, period) = m.destructured
        var hour = number(hourText) ?: return null
        var minute = colon.toIntOrNull() ?: 0
        if (hour > 24 && " e " in hourText) { // "vinte e cinco" como hora é 20:05
            minute = number(hourText.substringAfter(" e "))!!
            hour = number(hourText.substringBefore(" e "))!!
        }
        if (eMin.isNotEmpty()) minute = minutes(eMin)
        if (bareMin.isNotEmpty()) minute = number(bareMin)!!
        if (hour > 24 || minute > 59) return null
        val anchorText = if (anchor.isEmpty()) "" else original.substring(m.range.first, m.range.first + anchor.length).lowercase()
        val clear = colon.isNotEmpty() || period.isNotEmpty()
        val rank = when {
            anchorText.contains('à') || anchor == "at" -> 0
            clear -> 1
            anchor == "a" -> return null // "a uma reunião" não é hora
            anchor.isNotEmpty() || mark.isNotEmpty() || eMin == "meia" -> 2
            alarm -> 3
            else -> return null
        }
        return Triple(rank, m, Clock(hour % 24, minute, period.takeIf { it.isNotEmpty() }?.let(::partOf), hourText.startsWith("0")))
    }

    private fun minutes(text: String) = if (text == "meia") 30 else number(text) ?: 0

    private fun at(hour: Int, minute: Int, part: Part?): LocalTime {
        val h = when (part) {
            Part.AFTERNOON -> if (hour in 1..11) hour + 12 else hour
            Part.NIGHT -> if (hour in 5..11) hour + 12 else if (hour == 12) 0 else hour
            Part.MORNING, Part.DAWN -> if (hour == 12) 0 else hour
            null -> hour
        }
        return LocalTime.of(h, minute)
    }

    private fun partOf(text: String): Part = when {
        "madrugada" in text -> Part.DAWN
        "manha" in text || "morning" in text || text.trim().startsWith("a.m") || text.trim().startsWith("am") -> Part.MORNING
        "tarde" in text || "afternoon" in text || text.trim().startsWith("p") && "m" in text && "pela" !in text -> Part.AFTERNOON
        else -> Part.NIGHT
    }

    companion object {
        private const val HIDDEN = '\u0001'

        private val ONES = listOf(
            "zero", "um", "dois", "tres", "quatro", "cinco", "seis", "sete", "oito", "nove", "dez", "onze", "doze", "treze",
            "quatorze", "quinze", "dezesseis", "dezessete", "dezoito", "dezenove",
        ).withIndex().associate { it.value to it.index } + mapOf("uma" to 1, "duas" to 2, "catorze" to 14) + listOf(
            "", "one", "two", "three", "four", "five", "six", "seven", "eight", "nine", "ten", "eleven", "twelve", "thirteen",
            "fourteen", "fifteen", "sixteen", "seventeen", "eighteen", "nineteen",
        ).withIndex().drop(1).associate { it.value to it.index }
        private val TENS = mapOf(
            "vinte" to 20, "trinta" to 30, "quarenta" to 40, "cinquenta" to 50, "sessenta" to 60, "noventa" to 90,
            "twenty" to 20, "thirty" to 30, "forty" to 40, "fifty" to 50, "sixty" to 60, "ninety" to 90,
        )

        private fun any(words: Collection<String>) = words.sortedByDescending { it.length }.joinToString("|")
        private val NUM = "(?:\\d{1,4}|(?:${any(TENS.keys)})(?:(?: e |[ -])(?:${any(ONES.keys)}))?|${any(ONES.keys)})\\b"

        fun number(text: String): Int? {
            text.toIntOrNull()?.let { return it }
            ONES[text]?.let { return it }
            val words = text.split(Regex(" e |[ -]"))
            val tens = TENS[words[0]] ?: return null
            return tens + (words.getOrNull(1)?.let { ONES[it] } ?: 0)
        }

        private const val UNIT = "(segundos?|minutos?|min|horas?|dias?|semanas?|seconds?|secs?|minutes?|mins?|hours?|days?|weeks?)\\b"
        private val SPAN = "(?:(meia hora|half an hour)\\b|($NUM|an|a)[\\s-]*$UNIT" +
            "(?:\\s+(?:e|and)\\s+(meia|meio|a half)\\b|\\s+(?:(?:e|and)\\s+)?($NUM)\\s*$UNIT|\\s+e\\s+($NUM))?)"
        private val DURATION = Regex("\\b$SPAN")
        private val DURATION_FROM_NOW = Regex("\\b(?:em|daqui(?: a)?|dentro de|in)\\s+$SPAN")

        // segunda a domingo, duas vezes: português e inglês
        private val WEEKDAYS = listOf(
            "segunda", "terca", "quarta", "quinta", "sexta", "sabado", "domingo",
            "monday", "tuesday", "wednesday", "thursday", "friday", "saturday", "sunday",
        )
        private val WEEKDAY = "\\b(?:${WEEKDAYS.joinToString("|")})s?(?:[- ]feiras?)?\\b"
        private val MONTHS = listOf(
            "janeiro", "fevereiro", "marco", "abril", "maio", "junho",
            "julho", "agosto", "setembro", "outubro", "novembro", "dezembro",
        )
        private val EVERY_DAY = Regex("\\b(?:todos? (?:os )?dias?|diariamente|every ?day|daily)\\b")
        private val WORK_DAYS = Regex("\\b(?:(?:de |da )?segunda(?:-feira)? a sexta(?:-feira)?|(?:(?:nos|em|todos os) )?dias (?:de semana|uteis)|(?:on |every )?weekdays?|monday (?:to|through) friday)\\b")
        private val WEEKENDS = Regex("\\b(?:(?:nos|todos os|todo) )?(?:fins? de semana)\\b|\\b(?:on |every )?weekends?\\b")
        private val EVERY_WEEKDAY = Regex("\\b(?:toda|todo|todas as|todos os|every)\\s+$WEEKDAY(?:(?:,\\s*|\\s+e\\s+|\\s+and\\s+)$WEEKDAY)*")
        private val RELATIVE_DAY = Regex("\\b(?:(?:para|pra|de|for)\\s+)?(depois de amanha|(?:the )?day after tomorrow|amanha|tomorrow|hoje|today)\\b")
        private val MONTH_DAY = Regex("\\b(?:(?:no|para o|pro)\\s+)?dia\\s+(\\d{1,2})(?:/(\\d{1,2})|\\s+de\\s+(${MONTHS.joinToString("|")}))?\\b")
        private val ON_WEEKDAY = Regex("\\b(?:na|no|nesta|neste|para|pra|for|on|next|this|proxima|proximo)\\s+(?:proxim[ao]\\s+)?$WEEKDAY|\\b(?:segunda|terca|quarta|quinta|sexta)[- ]feira\\b")
        private val TONIGHT = Regex("\\b(?:tonight|this evening)\\b")
        private val LOOSE_PART = Regex("\\b(?:(?:de|a|pela)\\s+(?:manha|tarde|noite|madrugada)|(?:in the|this)\\s+(?:morning|afternoon|evening)|at night)\\b")

        private const val PERIOD = "(da manha|da tarde|da noite|da madrugada|in the morning|in the afternoon|in the evening|at night|[ap]\\.?\\s?m\\b\\.?)"
        private val NOON = Regex("\\b(?:(?:para o|para a|ao|a|as|at)\\s+)?(meio[- ]dia|meia[- ]noite|noon|midnight)\\b(?:\\s+e\\s+(meia\\b|$NUM))?")
        private val PAST_TO = Regex("\\b(?:at\\s+)?(half past|quarter past|quarter to)\\s+($NUM)(?:\\s*$PERIOD)?")
        private val CLOCK = Regex(
            "(?:\\b(para as|pras|as|at|a)\\s+)?(?<![\\w:/])(\\d{1,2}(?=h)|$NUM)" +
                "(?:\\s*(?::|h)\\s*(\\d{2})(?!\\d)(?:\\s*min\\b)?|\\s*(h\\b|hs\\b|horas?\\b|o'?clock\\b))?" +
                "(?:\\s+e\\s+(meia\\b|$NUM)(?:\\s+minutos?\\b)?|\\s+(fifteen|thirty|forty[- ]five|\\d{2})\\b)?" +
                "(?:\\s*$PERIOD)?(?![\\w:])",
        )
    }
}
