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
    /** "a cada 8 horas", em segundos; 0 é uma repetição que a AQUILA ainda não faz, como "todo mês" */
    val interval: Long? = null,
    /** uma data que não existe ou já passou */
    val badDate: Boolean = false,
    /** "às 7 e às 19": todas as horas ditas, na ordem; [time] é a primeira. */
    val times: List<LocalTime> = listOfNotNull(time),
) {
    /** "às 3" pode ser da madrugada ou da tarde, e errar custa caro. Das 5 às 11, sem mais nada, é de manhã. */
    val unclearPart get() = ambiguous && time!!.hour in 1..4
}

/** "em 3 dias" ainda aceita uma hora: "em 3 dias às 15h" */
fun wholeDays(duration: Duration?): Long? = duration?.seconds?.takeIf { it % 86400 == 0L }?.div(86400)

/** Lê datas, horas e durações em português e inglês. */
class WhenParser(private val original: String, private val now: LocalDateTime) {
    // as buscas usam mask.toString(): um resultado lido depois de hide() não pode mudar
    private val mask = StringBuilder(fold(original))
    private var badDate = false

    fun parse(alarm: Boolean = false, timer: Boolean = false): When {
        val never = if (timer) null else NEVER.find(mask.toString())?.also(::hide)
        val days = days()
        val interval = if (never != null) 0L else if (timer) null else interval()
        val duration = if (interval == null) duration(timer) else null
        var part: Part? = null
        var date = date()
        TONIGHT.find(mask.toString())?.let { hide(it); part = Part.NIGHT; date = date ?: now.toLocalDate() }
        val clocks = if (duration == null || wholeDays(duration) != null) clocks(alarm) else emptyList()
        val clock = clocks.firstOrNull()
        LOOSE_PART.find(mask.toString())?.let { hide(it); part = partOf(it.value) }
        val period = clock?.part ?: part
        val times = if (clocks.size > 1) inOrder(clocks, part) else listOfNotNull(clock?.let { at(it.hour, it.minute, period) })
        val time = times.firstOrNull()
        return When(
            duration, time,
            ambiguous = clocks.isNotEmpty() && part == null && clocks.all { it.part == null && !it.exact && it.hour in 1..11 },
            date, days, period, rest(), interval, badDate, times,
        )
    }

    private fun hide(m: MatchResult) { for (i in m.range) mask[i] = HIDDEN }

    private fun rest() = buildString {
        for (i in original.indices) if (mask[i] == HIDDEN) { if (lastOrNull() != ' ') append(' ') } else append(original[i])
    }.replace(Regex("\\s+"), " ").trim()

    private fun interval(): Long? {
        val m = EVERY.find(mask.toString()) ?: return null
        val (alone, from, to, unit) = m.destructured
        hide(m)
        if (from.isEmpty()) return (number(alone) ?: 1) * unit(unit)
        return if (number(from) == number(to)) number(from)!! * unit(unit) else 0L
    }

    private fun duration(timer: Boolean): Duration? {
        // "1h30" e "2 horas 15"
        (if (timer) HOUR_MINUTE else HOUR_MINUTE_FROM_NOW).find(mask.toString())?.let { m ->
            val seconds = m.groupValues[1].toLong() * 3600 + m.groupValues[2].toLong() * 60
            if (seconds > 0) { hide(m); return Duration.ofSeconds(seconds) }
        }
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
        listOf(EVERY_WEEKDAY, PLURAL_WEEKDAYS, WEEKDAY_LIST).firstNotNullOfOrNull { it.find(mask.toString()) }?.let { m ->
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
            val month = m.groupValues[2].toIntOrNull() ?: month(m.groupValues[4])
            // "dia 45" sem o mês pode ser outra coisa
            if (month != null || (m.groupValues[1].toIntOrNull() ?: 1) <= 31) return exact(m, m.groupValues[1], month, m.groupValues[3] + m.groupValues[5], today)
        }
        for (m in SLASH_DAY.findAll(mask.toString())) {
            val (said, first, second, year) = m.destructured
            // sem "em" ou "para", "1/2" é uma fração e "24/7" é um jeito de falar
            if (said.isEmpty() && year.isEmpty() && (FRACTION.matches("$first/$second") || "$first/$second" == "24/7")) continue
            val swapped = second.toInt() > 12
            val (day, month) = if (swapped) second to first else first to second
            if (month.toInt() !in 1..12 || day.toInt() !in 1..31) continue
            return exact(m, day, month.toInt(), year, today)
        }
        NAMED_DAY.find(mask.toString())?.let { m -> return exact(m, m.groupValues[1], month(m.groupValues[2]), m.groupValues[3], today) }
        ENGLISH_DAY.find(mask.toString())?.let { m -> return exact(m, m.groupValues[2], month(m.groupValues[1]), "", today) }
        WEEKEND.find(mask.toString())?.let { m ->
            hide(m)
            return generateSequence(today.plusDays(1)) { it.plusDays(1) }.first { it.dayOfWeek == DayOfWeek.SATURDAY }
        }
        (ON_WEEKDAY.find(mask.toString()) ?: BARE_WEEKDAY.find(mask.toString()))?.let { m ->
            hide(m)
            val target = weekday(Regex(WEEKDAY).find(m.value)!!.value)
            // no próprio dia, "na sexta" quer dizer a da semana que vem
            return generateSequence(today.plusDays(1)) { it.plusDays(1) }.first { it.dayOfWeek == target }
        }
        return null
    }

    private fun month(name: String): Int? = MONTHS.indexOf(name).takeIf { it >= 0 }?.let { it % 12 + 1 }

    /** Sem o ano, vale a próxima vez que o dia existir. */
    private fun exact(m: MatchResult, dayText: String, month: Int?, yearText: String, today: LocalDate): LocalDate? {
        hide(m)
        val day = dayText.toIntOrNull() ?: 1 // "primeiro"
        val found = if (yearText.isNotEmpty() && month != null) {
            val year = yearText.toInt().let { if (it < 100) 2000 + it else it }
            try { LocalDate.of(year, month, day) } catch (_: DateTimeException) { null }
        } else (0L..48L).firstNotNullOfOrNull { i ->
            val base = today.withDayOfMonth(1).plusMonths(i)
            if (month != null && base.monthValue != month) null
            else try { base.withDayOfMonth(day) } catch (_: DateTimeException) { null }?.takeIf { it >= today }
        }
        if (found == null || found < today) { badDate = true; return null }
        return found
    }

    private fun weekday(word: String): DayOfWeek =
        DayOfWeek.of((WEEKDAYS.indexOfFirst { word.startsWith(it) } % 7) + 1)

    private class Clock(val hour: Int, val minute: Int, val part: Part?, val exact: Boolean)

    /** "às 8 e às 10 da noite", "às 8, às 2 e às 8": o que falta em uma hora vem das vizinhas. */
    private fun inOrder(clocks: List<Clock>, part: Part?): List<LocalTime> {
        val said = clocks.toMutableList()
        for (i in said.indices.reversed().drop(1)) {
            val next = said[i + 1]
            if (said[i].part == null && !said[i].exact && next.part != null && next.hour - said[i].hour in 0..3 && (next.hour != said[i].hour || next.minute > said[i].minute))
                said[i] = Clock(said[i].hour, said[i].minute, next.part, false)
        }
        val times = mutableListOf<LocalTime>()
        for (c in said) {
            val time = at(c.hour, c.minute, c.part ?: part)
            val later = c.part == null && part == null && !c.exact && c.hour in 1..11 && times.isNotEmpty() && time <= times.last() && time.plusHours(12) > times.last()
            times += if (later) time.plusHours(12) else time
        }
        return times.distinct().take(6)
    }

    private fun clocks(alarm: Boolean): List<Clock> {
        // a lista é lida antes: clock() esconde a hora que escolher
        val text = mask.toString()
        val all = CLOCK.findAll(text).mapNotNull { m -> read(m, true)?.let { m to it } }.toList()
        var best: List<Pair<MatchResult, Triple<Int, MatchResult, Clock>>> = emptyList()
        var i = 0
        while (i < all.size) {
            var end = i
            while (end + 1 < all.size && AND.matches(text.substring(all[end].first.range.last + 1, all[end + 1].first.range.first))) end++
            // número solto só entra no meio: "às 8, 14 e 20h", mas não "às 8, 2 comprimidos"
            val group = all.subList(i, end + 1).dropLastWhile { it.second.first == 3 }.dropWhile { it.second.first == 3 }
            if (group.size > best.size) best = group
            i = end + 1
        }
        if (best.size < 2) return listOfNotNull(clock(alarm))
        for (at in best.first().first.range.first..best.last().first.range.last) mask[at] = HIDDEN
        return best.map { it.second.third }
    }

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
        private val AND = Regex("\\s*(?:,|(?:,\\s*)?\\b(?:e|and)\\b(?: tambem)?)\\s*")
        private const val HIDDEN = '\u0001'

        private val ONES = listOf(
            "zero", "um", "dois", "tres", "quatro", "cinco", "seis", "sete", "oito", "nove", "dez", "onze", "doze", "treze",
            "quatorze", "quinze", "dezesseis", "dezessete", "dezoito", "dezenove",
        ).withIndex().associate { it.value to it.index } + mapOf("uma" to 1, "duas" to 2, "catorze" to 14) + listOf(
            "", "one", "two", "three", "four", "five", "six", "seven", "eight", "nine", "ten", "eleven", "twelve", "thirteen",
            "fourteen", "fifteen", "sixteen", "seventeen", "eighteen", "nineteen",
        ).withIndex().drop(1).associate { it.value to it.index }
        private val TENS = mapOf(
            "vinte" to 20, "trinta" to 30, "quarenta" to 40, "cinquenta" to 50, "sessenta" to 60, "setenta" to 70, "oitenta" to 80, "noventa" to 90, "cem" to 100,
            "twenty" to 20, "thirty" to 30, "forty" to 40, "fifty" to 50, "sixty" to 60, "seventy" to 70, "eighty" to 80, "ninety" to 90,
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

        // o número pode vir colado: "10min"
        private val COUNT = "(?:\\d{1,4}(?!\\d)|$NUM)"
        private const val UNITS = "segundos?|segs?|minutos?|min|horas?|hrs?|hs?|dias?|semanas?|seconds?|secs?|minutes?|mins?|hours?|days?|weeks?"
        private const val UNIT = "($UNITS)\\b"
        private fun span(unit: String) = "(?:(meia hora|half an hour)\\b|($COUNT|an|a)[\\s-]*$unit" +
            "(?:\\s+(?:e|and)\\s+(meia|meio|a half)\\b|\\s+(?:(?:e|and)\\s+)?($COUNT)\\s*$unit|\\s+e\\s+($NUM))?)"
        private const val FROM_NOW = "\\b(?:em|daqui(?: a)?|dentro de|in)\\s+"
        private const val CLOCK_SPAN = "(\\d{1,2})\\s*(?:horas?|hrs?|hs?)\\s*(\\d{1,2})(?!\\d)(?:\\s*(?:minutos?|min|m)\\b)?(?!\\s*(?:s\\b|se[gc]))"
        // num timer, "5m" só pode ser minutos
        private val DURATION = Regex("\\b${span("($UNITS|m|s)\\b")}")
        private val DURATION_FROM_NOW = Regex(FROM_NOW + span(UNIT))
        private val HOUR_MINUTE = Regex("\\b$CLOCK_SPAN")
        private val HOUR_MINUTE_FROM_NOW = Regex(FROM_NOW + CLOCK_SPAN)
        /** "a cada 8 horas", "de 8 em 8 horas", "every 8 hours" */
        private val EVERY = Regex("\\b(?:(?:(?:a )?cada|every)\\s+(?:($COUNT)\\s*)?|(?:de )?($COUNT) em ($COUNT)\\s*)$UNIT")
        /** Repetições que não cabem em horas nem em dias da semana */
        private val NEVER = Regex(
            "\\b(?:todo|cada) dia (?:\\d{1,2}|primeiro)\\b(?!\\s*(?::|h\\b|hs\\b|horas?\\b|da (?:manha|tarde|noite)))|\\b(?:todos? (?:os )?|(?:a )?cada |every )(?:mes|meses|anos?|months?|years?)\\b|" +
                "\\b(?:de hora em hora|mensalmente|anualmente|monthly|yearly)\\b",
        )

        // segunda a domingo, duas vezes: português e inglês
        private val WEEKDAYS = listOf(
            "segunda", "terca", "quarta", "quinta", "sexta", "sabado", "domingo",
            "monday", "tuesday", "wednesday", "thursday", "friday", "saturday", "sunday",
        )
        private val WEEKDAY = "\\b(?:${WEEKDAYS.joinToString("|")})s?(?:[- ]feiras?)?\\b"
        private val MONTHS = listOf(
            "janeiro", "fevereiro", "marco", "abril", "maio", "junho",
            "julho", "agosto", "setembro", "outubro", "novembro", "dezembro",
            "january", "february", "march", "april", "may", "june", "july", "august", "september", "october", "november", "december",
        )
        private val EVERY_DAY = Regex("\\b(?:todos? (?:os )?dias?|(?:a )?cada dia|diariamente|every ?day|daily)\\b")
        private val WORK_DAYS = Regex("\\b(?:(?:de |da )?segunda(?:-feira)? a sexta(?:-feira)?|(?:(?:nos|em|todos os) )?dias (?:de semana|uteis)|(?:on |every )?weekdays?|monday (?:to|through) friday)\\b")
        private val WEEKENDS = Regex("\\b(?:nos fins|todos os fins|todo fim|aos fins) de semana\\b|\\b(?:on |every )weekends?\\b")
        private val EVERY_WEEKDAY = Regex("\\b(?:toda|todo|todas as|todos os|every)\\s+$WEEKDAY(?:(?:,\\s*|\\s+e\\s+|\\s+and\\s+)$WEEKDAY)*")
        private val RELATIVE_DAY = Regex("\\b(?:(?:para|pra|de|for)\\s+)?(depois de amanha|(?:the )?day after tomorrow|amanha|tomorrow|hoje|today)\\b")
        /** "às segundas e quartas" */
        private val PLURALS = "(?:(?:segundas|tercas|quartas|quintas|sextas)(?:[- ]feiras)?|sabados|domingos|(?:mon|tues|wednes|thurs|fri|satur|sun)days)\\b"
        private val PLURAL_WEEKDAYS = Regex("\\b(?:aos|as|nas|nos|on)\\s+$PLURALS(?:(?:,\\s*|\\s+e\\s+|\\s+and\\s+)(?:(?:aos|as|nas|nos)\\s+)?$PLURALS)*")
        /** "segunda e quarta": os dois dias, toda semana */
        private val WEEKDAY_LIST = Regex("(?:\\b(?:na|no|on)\\s+)?$WEEKDAY(?:,\\s*$WEEKDAY)*\\s+(?:e|and)\\s+(?:(?:na|no)\\s+)?$WEEKDAY")
        private val WEEKEND = Regex("\\b(?:(?:no|na|neste|nesse|este|esse|para o|pro|this|on the)\\s+)?(?:proximo\\s+)?(?:fim de semana|weekend)(?:\\s+que vem)?\\b")

        private val MONTH = "(${MONTHS.take(12).joinToString("|")})"
        private val MONTH_DAY = Regex("\\b(?:(?:em|no|para o|para|pro)\\s+)?dia\\s+(\\d{1,2}|primeiro)(?:/(\\d{1,2})(?:/(\\d{4}|\\d{2}))?|\\s+de\\s+$MONTH(?:\\s+de\\s+(\\d{4}))?)?\\b")
        private val SLASH_DAY = Regex("(?<![\\w/,.])(?:(em|no|para|pra|on|ate)\\s+)?(\\d{1,2})/(\\d{1,2})(?:/(\\d{4}|\\d{2}))?(?![\\w/])")
        private val FRACTION = Regex("[123]/[234]")
        // "rua 25 de março" é um endereço
        private val NAMED_DAY = Regex("(?<!\\bna )(?<!\\brua )(?<!\\bavenida )(?<!\\bpraca )\\b(?:(?:em|no|para|pra)\\s+)?(\\d{1,2}|primeiro)\\s+de\\s+$MONTH(?:\\s+de\\s+(\\d{4}))?\\b")
        private val ENGLISH_DAY = Regex("\\b(?:on\\s+)?(${MONTHS.drop(12).joinToString("|")})\\s+(\\d{1,2})(?:st|nd|rd|th)?\\b(?!\\s*(?::|[ap]\\.?m))")

        private const val ORDINALS = "segunda|terca|quarta|quinta|sexta"
        // "a segunda via" não é um dia
        private const val NOT_ORDINAL = "(?!\\s+(?:vias?|vez|vezes|partes?|parcelas?|prestacao|doses?|opcao|temporada|guerra|fase|etapa|serie|mao|edicao|pessoa|marcha|classe|chance|maior|melhor|turma|camada|sinfonia)\\b)"
        private const val COMING = "(?:\\s+que vem)?"
        // "o Domingos" é uma pessoa
        private val ON_WEEKDAY = Regex("\\b(?:na|no|nesta|neste|nessa|nesse|para|pra|for|on|next|this|proxima|proximo|ate)\\s+(?:[ao]\\s+)?(?:proxim[ao]\\s+)?(?!domingos\\b)$WEEKDAY$NOT_ORDINAL$COMING|\\b(?:$ORDINALS)[- ]feira\\b$COMING")
        /** Só o nome do dia: "me lembra sábado às 10" */
        private val BARE_WEEKDAY = Regex(
            "(?<!\\b(?:a|as|da|das|uma|minha|sua|cada|the) )\\b(?:$ORDINALS)\\b$NOT_ORDINAL$COMING|" +
                "(?<!\\bsanto )\\b(?:sabado|domingo|monday|tuesday|wednesday|thursday|friday|saturday|sunday)\\b$COMING",
        )
        private val TONIGHT = Regex("\\b(?:tonight|this evening)\\b")
        private val LOOSE_PART = Regex("\\b(?:(?:de|a|pela)\\s+(?:manha|tarde|noite|madrugada)|(?:in the|this)\\s+(?:morning|afternoon|evening)|at night)\\b")

        private const val PERIOD = "(da manha|da tarde|da noite|da madrugada|in the morning|in the afternoon|in the evening|at night|[ap]\\.?\\s?m\\b\\.?)"
        private val NOON = Regex("\\b(?:(?:para o|para a|ao|a|as|at)\\s+)?(meio[- ]dia|meia[- ]noite|noon|midnight)\\b(?:\\s+e\\s+(meia\\b|$NUM))?")
        private val PAST_TO = Regex("\\b(?:at\\s+)?(half past|quarter past|quarter to)\\s+($NUM)(?:\\s*$PERIOD)?")
        private val CLOCK = Regex(
            "(?:\\b((?:comecando|iniciando|a partir)\\s+(?:das?|as?)|para as|pras|as|at|a)\\s+)?(?<![\\w:/])(\\d{1,2}(?=h)|$NUM)" +
                "(?:\\s*(?::|h)\\s*(\\d{2})(?!\\d)(?:\\s*min\\b)?|\\s*(h\\b|hs\\b|horas?\\b|o'?clock\\b))?" +
                "(?:\\s+e\\s+(meia\\b|$NUM(?!\\s*(?:hs?|horas?)\\b))(?:\\s+minutos?\\b)?|\\s+(fifteen|thirty|forty[- ]five|\\d{2})\\b)?" +
                "(?:\\s*$PERIOD)?(?![\\w:])",
        )
    }
}
