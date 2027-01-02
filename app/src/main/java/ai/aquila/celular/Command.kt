package ai.aquila.celular

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

enum class MediaKey { PAUSE, RESUME, NEXT, PREVIOUS }

enum class Missing { REMINDER_TIME, REMINDER_TEXT, ALARM_TIME, TIMER_LENGTH, DAY_PART }

enum class Courtesy { HELLO, HOW_ARE_YOU, THANKS, BYE, OK, WHO, JOKE, TIRED, SAD, HAPPY, CRISIS, URGENT, DAY }

sealed interface Command {
    /** Conversa: responde na hora, sem pesquisar "olá" na Wikipédia. */
    data class Greet(val kind: Courtesy) : Command
    data class OpenApp(val name: String) : Command
    data class PlayMusic(val query: String?, val app: String?) : Command
    data class Media(val key: MediaKey) : Command
    /** [then] é o pedido do alarme seguinte: o relógio do celular recebe um por vez. */
    data class SetAlarm(val at: LocalDateTime, val days: Set<DayOfWeek>, val then: String? = null) : Command
    data class SetTimer(val seconds: Int) : Command
    data class Remind(val text: String, val at: LocalDateTime, val days: Set<DayOfWeek>) : Command
    /** Mais de um horário: "às 7 e às 19" */
    data class RemindAt(val text: String, val moments: List<LocalDateTime>, val days: Set<DayOfWeek>) : Command
    /** Repete todo dia, nos horários de [times]. */
    data class RemindEvery(val text: String, val hours: Int, val times: List<LocalTime>) : Command
    /** "todo mês", "a cada 5 horas" */
    data object RepeatUnsupported : Command
    /** A data não existe ou já passou. */
    data object BadDate : Command
    /** Falta um dado: a próxima frase completa este pedido. */
    data class Ask(val missing: Missing) : Command
    data object TimeHasPassed : Command
    /** O relógio do Android só aceita alarme para as próximas 24 horas. */
    data object AlarmTooFar : Command
    data object TimerTooLong : Command
    /** "toca algo que eu gosto" */
    data object PlayFavorite : Command
    data object TellHabits : Command
    /** "como está meu dia?" */
    data class TellDay(val day: LocalDate) : Command
    /** "lembra que eu não como carne" */
    data class Remember(val text: String) : Command
    data class Forget(val text: String) : Command
    data object ListReminders : Command
    /** "que horas eu tenho que acordar?" */
    data object NextAlarm : Command
    data object TellTime : Command
    data object TellDate : Command
    data object Help : Command
    /** Ordem que a AQUILA ainda não cumpre: não pode virar pergunta e sair do celular. */
    data object Unsupported : Command
}

/** Próxima data e hora, depois de [after], que cai em um dos [days]. */
fun nextOccurrence(time: LocalTime, days: Set<DayOfWeek>, after: LocalDateTime): LocalDateTime =
    generateSequence(after.toLocalDate()) { it.plusDays(1) }
        .map { it.atTime(time) }
        .first { it > after && it.dayOfWeek in days }

/** Transforma uma frase em uma ação, só com regras. Devolve null quando não é um pedido conhecido. */
class CommandParser(private val now: LocalDateTime) {

    fun parse(input: String): Command? {
        val whole = clean(input)
        if (whole.isEmpty()) return null
        if (CRISIS.containsMatchIn(fold(whole))) return Command.Greet(Courtesy.CRISIS)
        // "como está" sairia da frase como um cumprimento
        Day.asked(whole, now)?.let { return Command.TellDay(it) }
        // antes de clean(), que tira o "oi" do começo de "oi minha linda"
        (Talk.courtesy(input) ?: Talk.courtesy(whole))?.let { return Command.Greet(it) }
        // o cumprimento na frente não muda o pedido que vem depois
        val text = clean(Talk.withoutGreeting(whole))
        val f = fold(text)
        if (!URGENT.containsMatchIn(f)) {
            Memory.saying(if ('?' in input) "$text?" else text, now)?.let { return Command.Remember(it) }
            // sozinho, "esquece" é um "deixa para lá", e sairia de [text] como um cumprimento
            (Memory.forgetting(whole) ?: Memory.forgetting(text))?.let { return Command.Forget(it) }
        }
        return when {
            LIST_REMINDERS.containsMatchIn(f) -> Command.ListReminders
            REMINDER.find(f) != null -> reminder(text.substring(REMINDER.find(f)!!.range.last + 1))
            TIMER.containsMatchIn(f) -> timer(text)
            NEXT_ALARM.matches(f) -> Command.NextAlarm
            ALARM.find(f) != null -> alarm(text.substring(ALARM.find(f)!!.range.last + 1))
            TIME.matches(f) -> Command.TellTime
            DATE.matches(f) -> Command.TellDate
            HELP.matches(f) -> Command.Help
            HABITS.matches(f) -> Command.TellHabits
            FAVORITE.matches(f) -> Command.PlayFavorite
            else -> media(f) ?: music(text, f) ?: open(text, f) ?: if (URGENT.containsMatchIn(f)) Command.Greet(Courtesy.URGENT) else if (UNSUPPORTED.containsMatchIn(f)) Command.Unsupported else null
        }
    }

    private fun clean(input: String): String {
        var text = java.text.Normalizer.normalize(input, java.text.Normalizer.Form.NFC)
            .replace(Regex("\\s+"), " ").trim().trimEnd('.', '!', '?', ',', ' ')
        while (true) {
            val m = PREFIX.find(fold(text)) ?: break
            text = text.substring(m.range.last + 1)
        }
        SUFFIX.find(fold(text))?.let { text = text.substring(0, it.range.first) }
        return text.trim()
    }

    private fun reminder(tail: String): Command {
        val w = WhenParser(tail, now).parse()
        var text = w.rest
        while (true) {
            val m = LINK_START.find(fold(text)) ?: break
            text = text.substring(m.range.last + 1)
        }
        while (true) {
            val m = LINK_END.find(fold(text)) ?: break
            text = text.substring(0, m.range.first)
        }
        text = text.trim(' ', ',', ':', '-', '.')
        if (w.interval != null) {
            val hours = (w.interval / 3600).toInt()
            // só cabe no dia quando divide 24
            if (w.interval % 3600 != 0L || hours !in 2..24 || 24 % hours != 0) return Command.RepeatUnsupported
            if (text.isEmpty()) return Command.Ask(Missing.REMINDER_TEXT)
            val start = w.time ?: now.toLocalTime().withSecond(0).withNano(0)
            return Command.RemindEvery(text.replaceFirstChar { it.uppercase() }, hours, (0 until 24 / hours).map { start.plusHours(it * hours.toLong()) }.sorted())
        }
        if (w.badDate) return Command.BadDate
        val time = w.time ?: w.part?.let { LocalTime.of(it.defaultHour, 0) }
        val today = now.toLocalDate()
        // hoje vale a próxima vez; em outro dia não há como saber
        if (w.unclearPart && (w.days.isNotEmpty() || w.date != null && w.date != today || wholeDays(w.duration) != null)) return Command.Ask(Missing.DAY_PART)
        if (w.times.size > 1) {
            if (text.isEmpty()) return Command.Ask(Missing.REMINDER_TEXT)
            val date = wholeDays(w.duration)?.let(today::plusDays) ?: w.date
            val moments = w.times.map { if (w.days.isEmpty() && date != null) date.atTime(it) else nextOccurrence(it, w.days.ifEmpty { DayOfWeek.entries.toSet() }, now) }
            if (moments.any { it <= now }) return Command.TimeHasPassed
            return Command.RemindAt(text.replaceFirstChar { it.uppercase() }, moments.sorted(), w.days)
        }
        val at: LocalDateTime? = when {
            w.duration != null && time != null && wholeDays(w.duration) != null -> today.plusDays(wholeDays(w.duration)!!).atTime(time)
            w.duration != null -> now.plus(w.duration)
            w.days.isNotEmpty() -> nextOccurrence(time ?: LocalTime.of(9, 0), w.days, now)
            time == null -> w.date?.takeIf { it != today }?.atTime(9, 0)
            w.date != null && w.date != today -> w.date.atTime(time)
            else -> {
                val options = listOf(today.atTime(time)) + if (w.ambiguous) listOf(today.atTime(time.plusHours(12))) else emptyList()
                options.firstOrNull { it > now }
                    ?: if (w.date == null || time.hour == 0) today.plusDays(1).atTime(time) else return Command.TimeHasPassed
            }
        }
        if (at == null) return Command.Ask(if (text.isEmpty()) Missing.REMINDER_TEXT else Missing.REMINDER_TIME)
        if (text.isEmpty()) return Command.Ask(Missing.REMINDER_TEXT)
        return Command.Remind(text.replaceFirstChar { it.uppercase() }, at, w.days)
    }

    private fun timer(text: String): Command {
        if (Regex("\\b(?:cada|every)\\b").containsMatchIn(fold(text))) return Command.RepeatUnsupported
        val seconds = WhenParser(text, now).parse(timer = true).duration?.seconds ?: return Command.Ask(Missing.TIMER_LENGTH)
        return if (seconds > 86400) Command.TimerTooLong else Command.SetTimer(seconds.toInt())
    }

    private fun alarm(tail: String): Command {
        val w = WhenParser(tail, now).parse(alarm = true)
        if (w.interval != null) return Command.RepeatUnsupported
        if (w.badDate) return Command.BadDate
        w.duration?.let { return if (it.toHours() >= 24) Command.AlarmTooFar else Command.SetAlarm(now.plus(it).plusSeconds(59).withSecond(0).withNano(0), emptySet()) }
        var time = w.time ?: return Command.Ask(Missing.ALARM_TIME)
        // "hoje às 3", já de manhã, só pode ser à tarde
        if (w.ambiguous && w.times.size == 1 && w.date == now.toLocalDate() && w.date.atTime(time) <= now && w.date.atTime(time.plusHours(12)) > now) time = time.plusHours(12)
        else if (w.unclearPart) return Command.Ask(Missing.DAY_PART)
        // com o zero na frente a hora não deixa dúvida
        val then = w.times.drop(1).ifEmpty { null }?.let { more ->
            val on = when {
                w.days.size == 7 -> " todo dia"
                w.days.isNotEmpty() -> " toda " + w.days.sorted().joinToString(" e ") { DAYS_PT[it.ordinal] }
                w.date == now.toLocalDate() -> " hoje"
                w.date == now.toLocalDate().plusDays(1) -> " amanhã"
                else -> ""
            }
            "alarme" + more.joinToString(" e") { " às $it" } + on
        }
        if (w.days.isNotEmpty()) return Command.SetAlarm(nextOccurrence(time, w.days, now), w.days, then)
        val next = nextOccurrence(time, DayOfWeek.entries.toSet(), now)
        if (w.date != null && w.date != next.toLocalDate()) {
            return if (w.date == now.toLocalDate() && time.hour != 0) Command.TimeHasPassed else Command.AlarmTooFar
        }
        return Command.SetAlarm(next, emptySet(), then)
    }

    private fun media(f: String): Command? = when {
        PAUSE.matches(f) -> Command.Media(MediaKey.PAUSE)
        NEXT.matches(f) -> Command.Media(MediaKey.NEXT)
        PREVIOUS.matches(f) -> Command.Media(MediaKey.PREVIOUS)
        RESUME.matches(f) -> Command.Media(MediaKey.RESUME)
        else -> null
    }

    private fun music(text: String, f: String): Command? {
        val m = PLAY.find(f) ?: PUT_MUSIC.find(f) ?: return null
        var query = text.substring(m.range.last + 1)
        var app: String? = null
        MUSIC_APP.find(fold(query))?.let {
            app = it.groupValues[1]
            query = query.substring(0, it.range.first)
        }
        MUSIC_FILLER.find(fold(query))?.let { query = query.substring(it.range.last + 1) }
        query = query.trim(' ', ',')
        return Command.PlayMusic(query.ifEmpty { null }, app)
    }

    private fun open(text: String, f: String): Command? {
        val m = OPEN.find(f) ?: return null
        return text.substring(m.range.last + 1).trim().ifEmpty { null }?.let(Command::OpenApp)
    }

    private companion object {
        val DAYS_PT = listOf("segunda", "terça", "quarta", "quinta", "sexta", "sábado", "domingo")
        const val VERB = "(?:cri[ae]r?|colocar?|coloque|botar?|bote|poe|ponha|por|ativ[ae]r?|programar?|programe|marcar?|marque|defin[aei]r?|" +
            "ajust[ae]r?|ligar?|faz|faca|adicion[ae]r?|inici[ae]r?|quero|set|create|add|make|start|i want)"
        const val ARTICLE = "(?:(?:um|uma|o|a|os|as|meu|minha|the|an|my|novo|new)\\s+)*"

        val PREFIX = Regex("^(?:aquila|ei|hey|oi|ola|ok|por favor|please|(?:voce )?(?:pode|poderia|consegue)(?: me)?(?= \\w+r )|can you|could you|(?:eu )?(?:quero|preciso) que voce)\\b[\\s,]*(?=\\S)")
        val SUFFIX = Regex("[\\s,]+(?:por favor|please|pra mim|para mim|for me)$")

        // pedido de ajuda: vale em qualquer parte da frase e vem antes de tudo
        val CRISIS = Regex("\\b(?:(?:quero|queria|vontade de|prefiro) morrer|me matar|me suicidar|(?:tirar|acabar com) (?:a )?minha (?:propria )?vida|" +
            "nao (?:quero|aguento) mais viver|(?:pensando|pensei) em suicidio|want to die|kill myself|end my life|i(?:'?m| am) suicidal|don'?t want to (?:live|be alive))\\b")

        // sintomas de emergência, ditos por quem está sentindo; "o que causa dor no peito?" continua sendo pergunta
        val URGENT = Regex(
            "\\b(?:(?:es)?tou|to|sinto|sentindo|tenho|tendo|(?:es)?ta|i have|i(?:'?m| am) having|is having)\\b[^.?!]{0,30}\\b(?:(?:dor|dores|aperto|pressao)(?: \\w+)? no peito|falta de ar(?! condicionado)|infart\\w+|avc|derrame|" +
                "convuls\\w+|chest pain|(?:a )?(?:heart attack|stroke|seizure)|trouble breathing)\\b|" +
                "\\bnao (?:consigo|estou conseguindo|to conseguindo|consegue|esta conseguindo) respirar\\b(?! pelo nariz)|\\b(?:sangrando muito|nao para de sangrar)\\b|\\bcan(?:'?t|not) breathe\\b",
        )

        val LIST_REMINDERS = Regex("^(?:(?:quais|mostr\\w+|list\\w*|ver|veja|me|abr\\w+|apag\\w+|show|what|open|delete|sao|are|os|meus|the|my|todos|all)\\s+)*(?:lembretes|reminders)\\b" +
            "|^(?:apag|cancel|delet|remov|exclu|desmarc)\\w*\\s+(?:(?:o|os|meu|meus|todos|the|my|all)\\s+)*(?:lembrete|reminder)s?\\b")
        val REMINDER = Regex(
            "^(?:(?:me\\s+)?(?:re)?lembr[ae]r?(?:[- ]me)?|(?:$VERB\\s+)?(?:me\\s+)?$ARTICLE(?:lembrete|reminder)|remind me|" +
                "nao me deix[ae] esquecer|don'?t let me forget)\\b",
        )
        val TIMER = Regex("^(?:$VERB\\s+)?$ARTICLE(?:timer|temporizador|cronometro)\\b|^$VERB\\b.*\\btimer$")
        val ALARM = Regex("^(?:(?:$VERB\\s+)?(?:me\\s+)?$ARTICLE(?:alarme|despertador|alarm)|(?:me\\s+)?(?:acord[ae]r?|despert[ae]r?)(?:[- ]me)?|wake me(?: up)?)\\b")
        val NEXT_ALARM = Regex(
            "(?:(?:me|quais|qual|mostr\\w+|list\\w+|ver|veja|diz|diga|sao|e|os|o|meus?|proximos?|show|what|are|is|my|the|next)\\s+)+(?:alarmes|alarms|(?<=proximo )alarme|(?<=next )alarm)|" +
                "(?:eu )?(?:tenho|tem|ha) (?:algum |um )?alarme(?: (?:marcado|ligado|ativo|programado))?|(?:a )?que horas (?:e |toca )?(?:o )?(?:meu )?alarme(?: toca| vai tocar)?|" +
                "(?:a )?que horas (?:e que )?(?:eu )?(?:tenho que|tenho de|vou|preciso|devo) (?:acordar|levantar)",
        )
        val LINK_START = Regex("^(?:[\\s,:-]+|(?:do que|de|do|da|dos|das|que|para|pra|to|that|about|sobre|for)\\b\\s*)")
        val LINK_END = Regex("(?:[\\s,:-]+|\\s(?:de|para|pra|as|at|on|em|e))$")

        val TIME = Regex("(?:me )?(?:diz |diga |fala )?(?:que horas (?:sao|e)(?: agora)?|que horas|as horas|what time is it(?: now)?|what(?:'?s| is) the time)")
        val DATE = Regex("(?:que dia (?:da semana )?e hoje|hoje e que dia|qual (?:e )?a data(?: de hoje)?|what day is (?:it|today)(?: today)?|what(?:'?s| is) (?:the|today'?s) date(?: today)?)")
        val HELP = Regex("(?:ajuda|help|o que (?:voce )?(?:sabe|pode|consegue)(?: fazer)?|what can you do)")

        val HABITS = Regex("(?:o que|que) (?:(?:voce|vc) )?(?:(?:ja )?(?:sabe|aprendeu|anotou|guardou|lembra)) (?:sobre|de) mim|(?:o que|que) (?:e que )?eu (?:te |ja te )?(?:contei|falei|disse|pedi)(?: (?:para|pra) (?:voce )?(?:guardar|lembrar|gravar))?|(?:quais (?:sao )?)?(?:os )?meus gostos|what (?:do you (?:know|remember)|have you learned) about me")
        val FAVORITE = Regex("(?:toca|toque|tocar|bota|coloca|poe|play|quero ouvir)(?: (?:alguma coisa|algo|uma musica|musica|musicas|something|music|songs?))?" +
            " (?:(?:de )?que eu (?:gosto|gosta|curto|costumo ouvir)|(?:that )?i (?:like|love)|do meu gosto)")

        /** Só ordens claras, com verbo no começo. "Pesquisa ..." continua sendo o caminho para perguntar. */
        val UNSUPPORTED = Regex(
            listOf(
                // ligar para alguém, ligar ou desligar algo
                "(?:lig(?:a|ue|ar)|telefon(?:a|e|ar))\\s+(?:para|pra|pro|o|a|os|as|ao|aos|meu|minha)\\b",
                "(?:desliga|desligue|desligar|acende|acenda|acender|desativa|desative|desativar|ativa|ative|ativar|aumenta|aumente|aumentar|diminui|diminua|diminuir|abaixa|abaixe|abaixar)\\s+(?:o|a|os|as|meu|minha)\\b",
                "(?:coloc|bot)\\w*\\s+(?:o|meu)\\s+(?:celular|telefone)\\b",
                // mensagens
                "(?:manda|mande|envia|envie)\\b",
                "me\\s+avis[ae]\\s+(?:quando|se|assim que)\\b",
                "(?:mandar|enviar)\\s+.*\\b(?:mensagem|mensagens|msg|e-?mail|audio|foto|zap|whatsapp|sms)\\b",
                // apagar ou parar o que é de outro aplicativo
                "(?:apag|cancel|delet|remov|exclu|desmarc|stop|par[ae]r?)\\w*\\s+(?:(?:o|a|os|as|todos|todas|meu|minha|meus|minhas|the|my|all)\\s+)*(?:alarme|despertador|timer|temporizador|alarm|mensagem|mensagens|messages?|fotos?|photos?|evento|reuniao)s?\\b",
                // dinheiro, compras, agenda, câmera
                "(?:faz|faca|fazer|manda)\\s+(?:um|o)\\s+pix\\b",
                "(?:transfere|transfira|pague|paga|compre|compra|chame|chama|agende|agenda|marque|marca)\\s+(?:o|a|um|uma|meu|minha)\\b",
                "(?:tira|tire|tirar)\\s+(?:uma?\\s+)?(?:foto|selfie|print)\\b",
                // inglês
                "(?:call|phone)\\s+(?!of\\b|cent)",
                "(?:text|message)\\s+(?:my|mom|dad)\\b",
                "send\\s+(?:an?|the|my|him|her|them)\\b",
                "(?:turn|switch)\\s+(?:on|off|up|down)\\b",
                "take\\s+a\\s+(?:photo|picture|selfie|screenshot)\\b",
            ).joinToString("|", "^(?:", ")"),
        )

        const val SONG = "(?: (?:a|o|de|the|esta|essa|this))*(?: (?:musicas?|som|faixa|cancao|music|songs?|track))?"
        val PAUSE = Regex("(?:paus[ae]r?|par[ae]r?|pare|stop|pause)$SONG")
        val NEXT = Regex("(?:(?:toca|toque|tocar|vai para|pula para|play|go to)? ?(?:a |the )?(?:proxima|next)|pula|pular|pule|avanca|avancar|skip)$SONG")
        val PREVIOUS = Regex("(?:(?:toca|toque|volta para|play|go to)? ?(?:a |the )?(?:musica |faixa )?(?:anterior|previous))$SONG")
        val RESUME = Regex("(?:continu[ae]r?|retom[ae]r?|despaus[ae]r?|resume|unpause)(?: (?:a tocar|playing))?$SONG")

        val PLAY = Regex("^(?:toca|toque|tocar|play|(?:eu )?(?:quero |queria )?(?:ouvir|escutar)|i want to (?:hear|listen to)|listen to)\\b\\s*(?:ai )?")
        val PUT_MUSIC = Regex("^(?:colocar?|coloque|botar?|bote|poe|ponha|put on)\\s+(?=.*\\b(?:musicas?|som|playlist|album|tocar|music|song)\\b)(?:(?:para|pra) tocar\\s+)?")
        val MUSIC_APP = Regex("(?:^|\\s+)(?:no|na|on|in|pelo|pela|usando|with|using)\\s+(?:o |the |app )?(spotify|youtube music|youtube|deezer|amazon music|apple music|tidal|soundcloud|samsung music)$")
        val MUSIC_FILLER = Regex(
            "^(?:(?:um pouco de|uma?s?|a|o|as|os|some|the|any)\\s+)?(?:musicas?|som|cancao|music|songs?)\\b\\s*(?:(?:do|da|de|dos|das|by|from|of|chamada|called)\\b\\s*)?" +
                "|^(?:alguma coisa|qualquer coisa|something|anything)$",
        )
        val OPEN = Regex("^(?:abr[aei]r?|open|launch|inici[ae]r?|start)\\s+(?:(?:o|a|os|as|the|(?:app|aplicativo)(?: d[aeo])?|meu|my|up)\\s+)*")
    }
}
