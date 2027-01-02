package ai.aquila.celular

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle

/** "Como está meu dia?": junta o que já está no celular. O tempo entra depois, porque vem da internet. */
object Day {
    private const val WEEKDAY = "(?:segunda|terca|quarta|quinta|sexta)(?:[- ]feira)?|sabado|domingo"
    private const val ON = "(?: (?:de|da|do|para|pra|na|no|nesta|neste|on|for))?(?: (?:o dia de|a manha de))? (?:hoje|amanha|depois de amanha|$WEEKDAY|today|tomorrow)"
    private val ASKS = Regex(
        "^(?:(?:oi|ola|ei|e ai|bom dia|boa tarde|boa noite|aquila|entao|e|good morning|hi|hello|hey)[ ,!.]+)*(?:" +
            "como (?:e que |que )?(?:esta|ta|vai ser|vai estar|vai ficar|vai|sera|fica|anda) (?:o )?meu dia(?:$ON)?|" +
            "(?:(?:me )?(?:da|de|faz|faca|conta|conte|diz|diga|fala|fale|mostra|mostre|passa|quero|ver) )?(?:um |o )?resumo (?:do|de|para|pra|pro)(?: (?:o|meu))*(?: dia(?:$ON)?| hoje| amanha)|" +
            "(?:o )?que (?:e que )?(?:eu )?tenho(?: (?:para|pra) fazer)?(?: marcado| agendado| programado)?$ON|(?:o )?que me espera$ON|" +
            "(?:eu )?tenho (?:algo|alguma coisa|algum compromisso|compromissos?)(?: marcado)?$ON|" +
            "(?:(?:qual|quais|como|mostra|ver|me diz) )?(?:(?:e|sao|esta|ta) )?(?:a |os )?(?:minha agenda|minha programacao|meus compromissos)(?:$ON)?|" +
            "how(?:'?s| is) my day(?: looking)?(?:$ON)?|what do i have(?: to do)?$ON|(?:give me )?(?:my |the )?day summary)$",
    )

    /** O dia de que a pessoa quer o resumo, ou null quando a frase é outra coisa. */
    fun asked(text: String, now: LocalDateTime): LocalDate? {
        val f = fold(text).replace(Regex("\\s+"), " ").trim(' ', '.', '!', '?')
        return if (ASKS.matches(f)) on(text, now) ?: now.toLocalDate() else null
    }

    /** "e amanhã?", "e na sexta?", depois de um resumo. */
    fun another(text: String, now: LocalDateTime): LocalDate? {
        val f = fold(text).trim(' ', '.', '!', '?')
        return if (Regex("^(?:e |and )(?:(?:na|no|para|pra|on|for) )?(?:hoje|amanha|depois de amanha|$WEEKDAY|today|tomorrow)$").matches(f)) on(text, now) else null
    }

    private fun on(text: String, now: LocalDateTime) = WhenParser(text, now).parse().date

    private val MONTHS = "janeiro|fevereiro|marco|abril|maio|junho|julho|agosto|setembro|outubro|novembro|dezembro".split('|')
    private val WRITTEN = Regex("\\b(\\d{1,2}|primeiro)o? de (${MONTHS.joinToString("|")})\\b")
    private val NUMBERS = Regex("\\b(\\d{1,2})/(\\d{1,2})\\b")
    private val YEARLY = Regex("\\b(?:aniversario|nasci|nasceu|casei|casamos)\\b")

    /** As datas que a pessoa contou e que caem neste dia. */
    fun dates(notes: List<Note>, day: LocalDate): List<Note> = notes.filter { note ->
        val f = fold(note.text)
        YEARLY.containsMatchIn(f) && (
            WRITTEN.find(f)?.let { (it.groupValues[1].toIntOrNull() ?: 1) to MONTHS.indexOf(it.groupValues[2]) + 1 }
                ?: NUMBERS.find(f)?.let { it.groupValues[1].toInt() to it.groupValues[2].toInt() }
            ) == day.dayOfMonth to day.monthValue
    }

    /** O que ainda vai avisar neste dia, e hoje também o que passou sem aviso. Um item para cada texto. */
    fun reminders(all: List<Reminder>, day: LocalDate, now: LocalDateTime): List<Pair<String, List<Reminder>>> = all.filter { r ->
        val on = r.at.toLocalDate()
        on == day || r.days.isNotEmpty() && day > on && day.dayOfWeek in r.days || day == now.toLocalDate() && r.missed(now)
    }.groupBy { it.text }.toList().sortedBy { (_, same) -> same.minOf { it.at.toLocalTime() } }

    private val HOUR = DateTimeFormatter.ofPattern("HH:mm")

    fun tell(day: LocalDate, now: LocalDateTime, lang: Lang, reminders: List<Reminder>, notes: List<Note>, alarm: LocalDateTime?): String {
        val pt = lang == Lang.PT
        val locale = Brain.locale(lang)
        val week = day.dayOfWeek.getDisplayName(TextStyle.FULL, locale); val month = day.month.getDisplayName(TextStyle.FULL, locale)
        val date = if (pt) "$week, ${day.dayOfMonth} de $month" else "$week, $month ${day.dayOfMonth}"
        val name = when (day) {
            now.toLocalDate() -> if (pt) "Hoje" else "Today"
            now.toLocalDate().plusDays(1) -> if (pt) "Amanhã" else "Tomorrow"
            else -> null
        }
        val lines = mutableListOf(if (name == null) date.replaceFirstChar(Char::uppercase) + "." else if (pt) "$name é $date." else "$name is $date.")
        dates(notes, day).forEach { lines += if (pt) "Data especial: ${it.text}." else "Special date: ${it.text}." }
        val list = reminders(reminders, day, now)
        lines += when {
            list.isEmpty() -> if (pt) "Nenhum lembrete para esse dia.".takeIf { name == null } ?: "Nenhum lembrete para ${name!!.lowercase()}." else "No reminders for ${name?.lowercase() ?: "that day"}."
            list.size == 1 -> if (pt) "Você tem 1 lembrete:" else "You have 1 reminder:"
            else -> if (pt) "Você tem ${list.size} lembretes:" else "You have ${list.size} reminders:"
        }
        for ((text, same) in list) {
            val hours = same.map { it.at.toLocalTime() }.distinct().sorted().map { it.format(HOUR) }
            val late = same.all { it.missed(now) }
            lines += "• " + hours.joinToString(if (pt) " e " else " and ") + ", $text" + if (late) (if (pt) " (não avisado)" else " (missed)") else ""
        }
        if (alarm != null && alarm.toLocalDate() == day) lines += (if (pt) "Próximo alarme: " else "Next alarm: ") + alarm.toLocalTime().format(HOUR) + "."
        return lines.joinToString("\n")
    }
}
