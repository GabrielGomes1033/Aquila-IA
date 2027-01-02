package ai.aquila.celular

import android.app.AlarmManager
import android.app.SearchManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.provider.AlarmClock
import android.provider.MediaStore
import android.view.KeyEvent
import java.time.DayOfWeek
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

/** [open] é a tela a abrir; se ela falhar, vale o texto [failure]. [asks] indica que a AQUILA espera uma resposta. */
class Reply(
    val text: String,
    val lang: Lang,
    val open: Intent? = null,
    val failure: String = "",
    val asks: Boolean = false,
    val needsNotifications: Boolean = false,
    /** Não é uma ação: é uma pergunta para [Answers] */
    val question: Question? = null,
    /** O que anotar se a ação der certo */
    val habit: Habit? = null,
)

/** [fresh] ignora o que está salvo; [city] só vale para previsão do tempo; [chat] é conversa, sem pesquisa; [newCity] guarda a cidade se ela existir; [ready] é a fala para quando não há uma IA. */
class Question(val text: String, val fresh: Boolean = false, val city: String? = null, val chat: Boolean = false, val newCity: Boolean = false, val ready: String? = null,
    /** Uma lembrança que ajuda, mostrada depois da resposta. Não vai para nenhum serviço. */
    val aside: String? = null,
    /** O começo da resposta, que já está pronto: o resumo do dia, antes da previsão. */
    val lead: String? = null)

class InstalledApp(val label: String, val packageName: String, val component: ComponentName)

/** Decide o que fazer com cada pedido. Só o que a pessoa fala ou escreve no aplicativo chega aqui. */
class Brain(private val context: Context, private val prefs: Prefs, private val reminders: Reminders, private val habits: Habits = Habits(context), private val notes: Notes = Notes(context)) {
    init { Mind.load(context) }
    private val talker = Talker(prefs::style)
    private var pending: String? = null
    private var pendingWeather: String? = null
    private var lastQuestion: Question? = null
    /** O que a AQUILA acabou de oferecer, como um pedido: "sim" aceita. */
    private var offer: String? = null

    /** Qual lembrete apagar ou mudar: a próxima frase responde. */
    private var edit: EditWait? = null

    private enum class Topic { CHAT, JOKE, SEARCH, WEATHER, REMINDER, CLOCK, MUSIC, NOTE, DAY }
    /** Do que se falou por último, para entender "outra", "cancela" e "e no domingo?". */
    private var topic: Topic? = null
    /** A frase da conversa ou os números dos lembretes criados. */
    private var topicData = ""

    /** O que se conversa agora. Só vale enquanto a conversa não muda para uma ação ou pesquisa. */
    private var thread: Conversation.Thread? = null

    private fun about(topic: Topic, data: String = "") { this.topic = topic; topicData = data }

    /** O que falta responder e o assunto atual, para quando o Android recria a tela. */
    var state: Array<String?>
        get() = arrayOf(pending, pendingWeather, lastQuestion?.text, lastQuestion?.city, offer, topic?.name, topicData, thread?.save(), edit?.save())
        set(value) {
            pending = value[0]
            pendingWeather = value[1]
            lastQuestion = value[2]?.let { Question(it, city = value[3]) }
            offer = value.getOrNull(4)
            topic = Topic.entries.find { it.name == value.getOrNull(5) }
            topicData = value.getOrNull(6).orEmpty()
            thread = Conversation.Thread.load(value.getOrNull(7))
            edit = EditWait.load(value.getOrNull(8))
        }

    fun answer(input: String, now: LocalDateTime = LocalDateTime.now()): Reply {
        val waiting = pending
        pending = null
        val weather = pendingWeather
        pendingWeather = null
        val offered = offer
        offer = null
        val editing = edit
        edit = null
        val short = fold(input).replace(',', ' ').replace(SPACES, " ").trim(' ', '.', '!', '?')
        val before = topic
        val data = topicData
        topic = null
        if (before != Topic.CHAT) thread = null
        if (editing != null) settle(editing, input, short, now)?.let { return it }
        if (offered != null && (YES.matches(short) || SEARCH.containsMatchIn(offered) && AGAIN.matches(short))) return answer(offered, now)
        val idle = waiting == null && weather == null
        // "cancela o lembrete", logo depois de criar um, é o que acabou de ser criado
        val asked = Edits.read(input, now)
        // "adia mais 10 minutos", sem dizer qual
        if (idle && before != Topic.CLOCK && asked?.shift != null && !asked.explicit && !Edits.names(asked.name, now)) postpone(asked.shift, if (before == Topic.REMINDER) data else "", detectLang(input, prefs.lang), now)?.let { return it }
        if (idle && before == Topic.REMINDER) followUp(input, short, before, data, now)?.let { return it }
        // com uma pergunta aberta, "cancelar a assinatura" pode ser o texto do lembrete novo
        if (asked != null && (idle || asked.explicit)) edit(asked, detectLang(input, prefs.lang), now)?.let { return it }
        if (idle) Finished.read(input)?.let { said -> finish(said, detectLang(input, prefs.lang), now)?.let { return it } }
        if (idle && before != null && before != Topic.REMINDER) followUp(input, short, before, data, now)?.let { return it }
        // "sim" no meio de uma conversa continua a conversa
        if (idle && offered == null && before == Topic.CHAT && short in LOOSE) return chat(input.trim(), detectLang(input, prefs.lang))
        // um "sim" ou "não" solto não é assunto para pesquisar
        if ((waiting != null || weather != null || offered != null || short in LOOSE) && CANCEL.matches(short) || waiting == null && weather == null && short in LOOSE)
            return Reply(talker.say(Say.OK, detectLang(input, prefs.lang)), detectLang(input, prefs.lang))
        val parser = CommandParser(now)
        // "Pará" é uma cidade; sem o acento, é um pedido para parar a música
        val direct = if (weather != null && input.trim(' ', '.').equals("Pará", ignoreCase = true)) null else parser.parse(input)
        // "ligar para a mãe" pode ser o texto do lembrete que faltava
        if (waiting != null && (direct == null || direct == Command.Unsupported)) {
            val full = if (parser.parse(waiting) == Command.Ask(Missing.DAY_PART)) withPart(waiting, input, now) else "$waiting $input"
            val command = parser.parse(full)
            if (command != null && command !is Command.Ask && command != Command.Unsupported) return run(command, full, detectLang(waiting, prefs.lang), now)
            // a resposta não completou o pedido: pergunta de novo, a menos que seja outro assunto
            if (command is Command.Ask && direct == null && !changesSubject(input)) {
                val lang = detectLang(waiting, prefs.lang)
                if (command != parser.parse(waiting)) return run(command, full, lang, now)
                pending = waiting
                return Reply(if (lang == Lang.PT) "Não entendi. ${example(command.missing, lang)} Para desistir, diga \"cancela\"."
                    else "I didn't get that. ${example(command.missing, lang)} To give up, say \"cancel\".", lang, asks = true)
            }
        }
        // no meio de uma conversa em português, o "a" de "foi de 3 a 0" não é inglês
        val lang = detectLang(if (thread != null) input.replace(Regex("(?i)\\ba\\b"), "") else input, if (thread != null) Lang.PT else prefs.lang)
        if (direct is Command.Greet && direct.kind == Courtesy.HOW_ARE_YOU && before == Topic.CHAT && '?' !in input && Talk.courtesy(data).let { it == Courtesy.HOW_ARE_YOU || it == Courtesy.DAY }) {
            // ela perguntou "e você?": "tudo bem também" é a resposta
            about(Topic.CHAT)
            thread = Conversation.Thread(Theme.LIGHT)
            return Reply(if (lang == Lang.PT) "Que bom! O que você anda fazendo de bom?" else "Glad to hear it! What have you been up to?", lang)
        }
        if (direct != null) {
            // "obrigada" não encerra o assunto
            if (direct is Command.Greet && (direct.kind == Courtesy.THANKS || direct.kind == Courtesy.OK)) { topic = before; topicData = data }
            return run(direct, input, lang, now)
        }
        recall(input, lang)?.let { return it }
        Calc.solve(Talk.withoutGreeting(input), lang)?.let { return Reply(it, lang) }
        // só guarda a cidade depois que a previsão confirmar que ela existe
        if (weather != null && !changesSubject(input)) return ask(Question(weather, city = Weather.cleanCity(input), newCity = true), detectLang(weather, prefs.lang))
        guess(input, lang, now)?.let { return it }
        return question(input.trim(), lang, before == Topic.CHAT)
    }

    /** Responde com o que a pessoa contou, antes de pensar em pesquisar. */
    private fun recall(input: String, lang: Lang): Reply? {
        val asked = Talk.withoutGreeting(input)
        val found = Memory.recall(asked, notes.all()).ifEmpty {
            return if (!Memory.untold(asked)) null else Reply("Você ainda não me contou isso. Se quiser, diga \"lembra que...\" e eu guardo só neste celular.", lang)
        }
        about(Topic.NOTE, found.singleOrNull()?.id?.toString().orEmpty())
        return Reply((if (lang == Lang.PT) "Você me contou: " else "You told me: ") + found.joinToString("; ") { "\"${it.text}\"" } + ".", lang)
    }

    private fun chat(text: String, lang: Lang): Reply {
        about(Topic.CHAT, text)
        SmallTalk.fixed(text, lang)?.let { return Reply(it, lang) }
        val known = notes.all()
        val aside = Memory.aside(text, known)
        if (lang != Lang.PT) return Reply("", lang, question = Question(text, chat = true, aside = aside))
        val before = thread?.who
        val turn = Conversation.reply(text, thread)
        thread = turn.thread
        return Reply("", lang, question = Question(text, chat = true, ready = if (turn.thread?.who == before) turn.text else Memory.named(turn.text, turn.thread?.who, known), aside = aside))
    }

    /** Um pedido dito de outro jeito. O que não é certeza vira uma oferta, e nada acontece antes do "sim". */
    private fun guess(input: String, lang: Lang, now: LocalDateTime): Reply? {
        val guess = Rephrase(now).guess(input) ?: return null
        val command = guess.command
        // "tem como abrir uma empresa?" não é sobre um aplicativo
        if (command is Command.OpenApp && (Regex("^(?:um|uma)\\b").containsMatchIn(fold(command.name)) || command.name.split(' ').size > 2) && findApp(command.name) == null) return null
        if (guess.sure) return run(command, guess.phrase, lang, now)
        val pt = lang == Lang.PT
        val text = when (command) {
            is Command.SetAlarm -> "Quer que eu crie um alarme para ${moment(command.at, command.days, lang, now)}?"
            is Command.Remind -> "Quer que eu te lembre ${moment(command.at, command.days, lang, now)}? ${command.text}."
            is Command.RemindAt -> "Quer que eu te lembre ${moments(command, lang, now)}? ${command.text}."
            is Command.PlayMusic -> "Quer que eu toque ${command.query ?: "uma música"}?"
            is Command.Ask -> when (command.missing) {
                Missing.ALARM_TIME -> "Quer que eu crie um alarme?"
                Missing.TIMER_LENGTH -> "Quer que eu crie um timer?"
                else -> "Quer que eu crie um lembrete?"
            }
            else -> return null
        }
        offer = guess.phrase
        return Reply(if (pt) text else "Do you want me to do that? ${guess.phrase}", lang, asks = true)
    }

    private fun describe(same: List<Reminder>, lang: Lang, now: LocalDateTime) =
        "${same[0].text}, " + (if (!same[0].missed(now)) "" else if (lang == Lang.PT) "não avisado: " else "missed: ") + moment(same[0].at, same[0].days, lang, now, same.map { it.at.toLocalTime() })

    /** Apaga ou muda um lembrete que já existe. Devolve null quando a frase não é sobre um deles. */
    private fun edit(asked: Edit, lang: Lang, now: LocalDateTime): Reply? {
        val pt = lang == Lang.PT
        val all = reminders.all()
        if (!asked.explicit && (!Edits.hasWords(asked.name, now) || asked.delete.not() && asked.target == null && asked.shift == null)) return null
        if (all.isEmpty()) return if (asked.explicit) Reply(talker.say(Say.NO_REMINDERS, lang), lang) else null
        val found = Edits.find(asked.name, all, now)
        if (found.isEmpty()) return if (!asked.explicit) null else Reply(
            (if (pt) "Não achei esse lembrete. Os que você tem:" else "I couldn't find that reminder. The ones you have:") + Reminders.together(all).joinToString("") { "\n• " + describe(it, lang, now) }, lang)
        // "hoje pula a vitamina", já adiada só hoje: o aviso único e o de todo dia são o mesmo lembrete
        val skips = asked.delete && asked.once && found.any { it.days.isNotEmpty() }
        val groups = if (skips) found.groupBy { it.text }.values.toList() else if (asked.shift != null) found.groupBy { it.text }.values.map { same -> Reminders.together(pending(same)) }.flatten() else Reminders.together(found)
        val repeats = skips || groups.flatten().all { it.days.isNotEmpty() }
        val day = asked.day ?: if (repeats) Edits.dayIn(asked.name, now) else null
        // "só hoje" em um lembrete de uma vez só não muda nada no pedido
        val once = repeats && (asked.once || !asked.delete && Edits.isOnce(asked.target, asked.shift, now))
        if (asked.delete && once && (groups.size == 1 || asked.all)) return skip(groups, day, lang, now)
        if (asked.delete && (groups.size == 1 || asked.all)) return confirm(groups, groups.size == Reminders.together(all).size && groups.size > 1, lang, now)
        // um lembrete com vários horários: para mudar todas as vezes, é preciso saber qual deles
        val whole = asked.delete || groups.size > 1 || once || asked.shift != null || found[0].days.isNotEmpty() && asked.target == null || asked.target != null && WhenParser(asked.target, now).parse().times.size > 1
        val each = if (whole) groups else found.map(::listOf)
        if (each.size == 1) return change(each[0], asked.target, asked.shift, once, day, lang, now)
        return pick(EditWait(if (asked.delete) EditWait.Step.PICK_DELETE else EditWait.Step.PICK_CHANGE, each.map { g -> g.map { it.id } }, asked.target, asked.shift, if (asked.delete) skips else asked.once, day), each, "", lang, now)
    }

    /** O que se repete só guarda a próxima vez: é a única que dá para pular ou mudar sozinha. */
    private fun onlyNext(mine: List<Reminder>, lang: Lang, now: LocalDateTime) = mine.minBy { it.at }.let { next ->
        Reply(if (lang == Lang.PT) "\"${next.text}\" se repete, e de uma vez só eu consigo mudar a próxima: ${moment(next.at, emptySet(), lang, now)}." else
            "\"${next.text}\" repeats, and the only single time I can change is the next one: ${moment(next.at, emptySet(), lang, now)}.", lang)
    }

    private fun skip(groups: List<List<Reminder>>, day: LocalDate?, lang: Lang, now: LocalDateTime): Reply {
        val pt = lang == Lang.PT
        val lines = groups.map { mine ->
            val on = day ?: mine.minOf { it.at }.toLocalDate()
            val turns = mine.filter { it.at.toLocalDate() == on }.sortedBy { it.at }
            if (turns.isEmpty()) return onlyNext(mine, lang, now)
            turns to mine
        }.map { (turns, mine) ->
            val skipped = moment(turns[0].at, emptySet(), lang, now, turns.map { it.at.toLocalTime() })
            turns.forEach { if (it.days.isEmpty()) reminders.delete(it.id) else reminders.skip(it) }
            val ids = mine.map { it.id }
            val next = reminders.all().filter { it.id in ids }.minOf { it.at }
            if (pt) "Não vou avisar $skipped: ${mine[0].text}.\nO próximo aviso é ${moment(next, emptySet(), lang, now)}." else "I won't remind you $skipped: ${mine[0].text}.\nThe next one is ${moment(next, emptySet(), lang, now)}."
        }
        return Reply(lines.joinToString("\n"), lang)
    }

    /** Muda só uma vez do que se repete: pula a próxima e cria um aviso único no lugar. */
    private fun changeOnce(mine: List<Reminder>, target: String?, shift: Duration?, day: LocalDate?, lang: Lang, now: LocalDateTime): Reply {
        val pt = lang == Lang.PT
        val fired = mine.filter { Edits.justFired(it, now) }.maxByOrNull { it.at.toLocalTime() }
        val again = fired != null && shift != null && !shift.isNegative && (day == null || day == now.toLocalDate())
        val old = if (again) fired!! else mine.filter { day == null || it.at.toLocalDate() == day }.minByOrNull { it.at } ?: return onlyNext(mine, lang, now)
        val w = target?.let { WhenParser(it, now).parse() }
        val at = when {
            again -> now.withSecond(0).withNano(0).plus(shift)
            w != null && w.date == null && w.duration == null -> old.at.toLocalDate().atTime(Edits.time(w, old.at.toLocalTime()))
            else -> Edits.moved(old, target, shift, now).at
        }
        if (at <= now) return Reply(talker.say(Say.PASSED, lang), lang)
        if (!again && Edits.isTurn(old, at)) return skip(listOf(listOf(old)), null, lang, now)
        // "para as 9 de amanhã", com outro aviso antes: não dá para saber qual das vezes muda
        if (!again && shift == null && at.toLocalDate() > old.at.toLocalDate() && at.dayOfWeek in old.days) return onlyNext(mine, lang, now)
        if (!again) reminders.skip(old)
        about(Topic.REMINDER, "${reminders.add(old.text, at, emptySet()).id}")
        return Reply(if (pt) "Só desta vez, aviso ${moment(at, emptySet(), lang, now)}: ${old.text}\nDepois continua ${moment(old.at, old.days, lang, now)}." else
            "Just this once, I'll remind you ${moment(at, emptySet(), lang, now)}: ${old.text}\nAfter that it stays ${moment(old.at, old.days, lang, now)}.", lang, needsNotifications = true)
    }

    /** Vale para o lembrete de que se falou, o que acabou de tocar ou o que já foi adiado e está para tocar. */
    private fun postpone(shift: Duration, data: String, lang: Lang, now: LocalDateTime): Reply? {
        val all = reminders.all()
        if (all.isEmpty()) return null
        val ids = data.split(',').mapNotNull(String::toLongOrNull)
        val near = all.filter { it.id in ids }.ifEmpty { all.filter { if (it.days.isEmpty()) it.at <= now.plusHours(1) else Edits.justFired(it, now) } }.ifEmpty { all }
        val groups = near.groupBy { it.text }.values.map(::pending)
        if (groups.size == 1) return change(groups[0], null, shift, groups[0].all { it.days.isNotEmpty() }, null, lang, now)
        return pick(EditWait(EditWait.Step.PICK_CHANGE, groups.map { g -> g.map { it.id } }, shift = shift), groups, "", lang, now)
    }

    /** O mesmo lembrete, com um aviso adiado à espera: "adia mais" é sobre esse aviso. */
    private fun pending(same: List<Reminder>) = same.filter { it.days.isEmpty() }.minByOrNull { it.at }?.let(::listOf) ?: same

    /** "Já tomei o remédio": tira o que é de uma vez só, com confirmação, ou pula só a vez de hoje. */
    private fun finish(said: Finished, lang: Lang, now: LocalDateTime): Reply? {
        val groups = Finished.find(said, reminders.all()).groupBy { it.text }.values.toList()
        if (groups.size > 1) return pick(EditWait(EditWait.Step.PICK_DONE, groups.map { g -> g.map { it.id } }), groups, "", lang, now)
        return groups.firstOrNull()?.let { finish(it, lang, now) }
    }

    private fun finish(same: List<Reminder>, lang: Lang, now: LocalDateTime): Reply {
        val pt = lang == Lang.PT
        val (once, repeats) = same.partition { it.days.isEmpty() }
        if (repeats.isEmpty()) return confirm(listOf(listOf(once.minBy { it.at })), false, lang, now, if (pt) "Boa! Tiro este lembrete da lista? " else "Nice! Should I take this reminder off the list? ")
        reminders.dismiss(same[0].text)
        // adiado só hoje, ou a vez que está para avisar
        val put = once.filter { it.at.toLocalDate() <= now.toLocalDate() }.minByOrNull { it.at }
        val turn = put ?: Finished.turn(repeats, now)
        if (put != null) reminders.delete(put.id) else if (turn != null) reminders.skip(turn)
        val next = moment(reminders.all().filter { it.text == same[0].text }.minOf { it.at }, emptySet(), lang, now)
        if (turn == null) return Reply(if (pt) "Boa! O próximo aviso continua $next: ${same[0].text}." else "Nice! The next one is still $next: ${same[0].text}.", lang)
        val skipped = moment(turn.at, emptySet(), lang, now)
        return Reply(if (pt) "Boa! Então não aviso $skipped: ${same[0].text}.\nO próximo aviso é $next." else "Nice! I won't remind you $skipped, then: ${same[0].text}.\nThe next one is $next.", lang)
    }

    private fun pick(wait: EditWait, groups: List<List<Reminder>>, start: String, lang: Lang, now: LocalDateTime): Reply {
        edit = wait
        val pt = lang == Lang.PT
        val which = if (wait.step == EditWait.Step.PICK_DONE) (if (pt) "Boa! Qual deles você já fez?" else "Nice! Which one did you do?") else if (wait.step == EditWait.Step.PICK_DELETE && wait.once) (if (pt) "Qual deles devo pular?" else "Which one should I skip?") else if (wait.step == EditWait.Step.PICK_DELETE) (if (pt) "Qual deles devo apagar?" else "Which one should I delete?") else if (pt) "Qual deles devo mudar?" else "Which one should I change?"
        return Reply(start + which + groups.withIndex().joinToString("") { (i, same) -> "\n${i + 1}. ${describe(same, lang, now)}" }, lang, asks = true)
    }

    private fun confirm(groups: List<List<Reminder>>, everything: Boolean, lang: Lang, now: LocalDateTime, start: String? = null): Reply {
        val pt = lang == Lang.PT
        edit = EditWait(EditWait.Step.CONFIRM, groups.map { g -> g.map { it.id } })
        if (groups.size > 1) return Reply(
            (if (everything) (if (pt) "Apago todos os seus ${groups.size} lembretes?" else "Delete all ${groups.size} of your reminders?") else if (pt) "Apago estes ${groups.size} lembretes?" else "Delete these ${groups.size} reminders?") +
                groups.joinToString("") { "\n• " + describe(it, lang, now) }, lang, asks = true)
        val repeats = if (groups[0][0].days.isEmpty()) "" else if (pt) " Ele se repete, e eu apago todas as vezes." else " It repeats, and I would delete every one."
        return Reply((start ?: if (pt) "Apago este lembrete? " else "Delete this reminder? ") + describe(groups[0], lang, now) + "." + repeats, lang, asks = true)
    }

    private fun erase(groups: List<List<Reminder>>, lang: Lang): Reply {
        val pt = lang == Lang.PT
        groups.flatten().forEach { reminders.delete(it.id) }
        return Reply(when (groups.size) {
            0 -> if (pt) "Esse lembrete já não está mais na lista." else "That reminder is no longer on the list."
            1 -> if (pt) "Apaguei o lembrete: ${groups[0][0].text}." else "I deleted the reminder: ${groups[0][0].text}."
            else -> if (pt) "Apaguei ${groups.size} lembretes." else "I deleted ${groups.size} reminders."
        }, lang)
    }

    private fun change(mine: List<Reminder>, target: String?, shift: Duration?, once: Boolean, day: LocalDate?, lang: Lang, now: LocalDateTime): Reply {
        val pt = lang == Lang.PT
        val old = mine[0]
        if (target == null && shift == null) {
            edit = EditWait(EditWait.Step.WHEN, listOf(mine.map { it.id }), once = once, day = day)
            return Reply((if (pt) "Mudo para quando? " else "Change it to when? ") + describe(mine, lang, now) + ".", lang, asks = true)
        }
        val w = target?.let { WhenParser(it, now).parse() }
        if (w?.badDate == true) return run(Command.BadDate, target, lang, now)
        if (w != null && w.times.size > 1 && w.duration == null) return retime(mine, w, lang, now)
        if (old.days.isNotEmpty() && (once || Edits.isOnce(target, shift, now))) return changeOnce(mine, target, shift, day, lang, now)
        val new = Edits.moved(old, target, shift, now)
        if (new.at <= now) return Reply(talker.say(Say.PASSED, lang), lang)
        val id = reminders.add(new.text, new.at, new.days).id
        reminders.delete(old.id)
        about(Topic.REMINDER, "$id")
        return Reply(if (pt) "Mudei para ${moment(new.at, new.days, lang, now)}: ${old.text}\nAntes era ${moment(old.at, old.days, lang, now)}." else
            "Changed to ${moment(new.at, new.days, lang, now)}: ${old.text}\nIt was ${moment(old.at, old.days, lang, now)}.", lang, needsNotifications = true)
    }

    /** Troca os horários por dois ou mais: "para as 8 e as 20". */
    private fun retime(mine: List<Reminder>, w: When, lang: Lang, now: LocalDateTime): Reply {
        val old = mine[0]
        val days = w.days.ifEmpty { old.days }
        val moments = w.times.map { if (days.isEmpty() && w.date != null) w.date.atTime(it) else nextOccurrence(it, days.ifEmpty { DayOfWeek.entries.toSet() }, now) }.sorted()
        if (w.badDate || moments.any { it <= now }) { about(Topic.REMINDER, mine.joinToString(",") { "${it.id}" }); return Reply(talker.say(Say.PASSED, lang), lang) }
        about(Topic.REMINDER, moments.map { reminders.add(old.text, it, days).id }.joinToString(","))
        mine.forEach { reminders.delete(it.id) }
        return Reply((if (lang == Lang.PT) "Mudei para " else "Changed to ") + "${moments(Command.RemindAt(old.text, moments, days), lang, now)}: ${old.text}", lang, needsNotifications = true)
    }

    /** A resposta a "apago?", "qual deles?" ou "para quando?". Null quando a pessoa mudou de assunto, e aí nada muda. */
    private fun settle(wait: EditWait, input: String, short: String, now: LocalDateTime): Reply? {
        val lang = detectLang(input, prefs.lang)
        val pt = lang == Lang.PT
        // um deles pode ter tocado enquanto isso
        val all = reminders.all()
        val groups = wait.groups.map { ids -> all.filter { it.id in ids } }.filter { it.isNotEmpty() }
        if (wait.step == EditWait.Step.CONFIRM && (YES.matches(short) || Edits.YES.matches(short))) return erase(groups, lang)
        if (CANCEL.matches(short)) return Reply(if (pt) "Tudo bem, não mexi em nada." else "Okay, I didn't change anything.", lang)
        if (groups.isEmpty() || wait.step == EditWait.Step.CONFIRM) return null
        if (wait.step == EditWait.Step.WHEN) {
            val target = input.trim(' ', '.', '!', '?').replace(Regex("(?i)^(?:(?:muda|mude|change) )?(?:(?:para|pra|pro|to) )?"), "")
            return if (Edits.isWhen(target, now)) change(groups[0], target, null, wait.once, wait.day, lang, now) else null
        }
        val delete = wait.step == EditWait.Step.PICK_DELETE
        fun gone(which: List<List<Reminder>>) = if (wait.once && which.all { same -> same.any { it.days.isNotEmpty() } }) skip(which, wait.day, lang, now) else erase(which, lang)
        if (delete && Edits.ALL.matches(short)) return gone(groups)
        // a posição é a da lista mostrada, mesmo que um já tenha saído dela
        val at = Edits.position(input, wait.groups.size)
        val chosen = if (at != null) groups.filter { g -> g[0].id in wait.groups[at] } else if (!Edits.names(short, now)) emptyList() else {
            val ids = Edits.find(input.trim(' ', '.', '!', '?'), groups.flatten(), now).map { it.id }
            groups.filter { g -> g.any { it.id in ids } }
        }
        if (chosen.size == 1 && wait.step == EditWait.Step.PICK_DONE) return finish(chosen[0], lang, now)
        if (chosen.size == 1) return if (delete) gone(chosen) else change(chosen[0], wait.target, wait.shift, wait.once, wait.day, lang, now)
        if (chosen.isEmpty() && !Edits.isPick(input) && !YES.matches(short)) return null
        val left = chosen.ifEmpty { groups }
        return pick(EditWait(wait.step, left.map { g -> g.map { it.id } }, wait.target, wait.shift, wait.once, wait.day), left, if (chosen.isEmpty()) (if (pt) "Não entendi qual. " else "I didn't get which one. ") else "", lang, now)
    }

    /** Frases que só fazem sentido com o assunto anterior. */
    private fun followUp(input: String, f: String, topic: Topic, data: String, now: LocalDateTime): Reply? {
        val lang = detectLang(input, prefs.lang)
        val pt = lang == Lang.PT
        if (MORE.matches(f)) when (topic) {
            Topic.JOKE -> return run(Command.Greet(Courtesy.JOKE), input, lang, now)
            Topic.MUSIC -> return run(Command.Media(MediaKey.NEXT), input, lang, now)
            Topic.CHAT -> if (SmallTalk.canRepeat(data)) return chat(data, lang)
            else -> {}
        }
        val last = lastQuestion
        if (REPEAT.matches(f) && last != null && (topic == Topic.SEARCH || topic == Topic.WEATHER)) return ask(Question(last.text, city = last.city), detectLang(last.text, lang))
        when (topic) {
            Topic.DAY -> return Day.another(input, now)?.let { run(Command.TellDay(it), input, lang, now) }
            Topic.NOTE -> {
                if (!UNDO.matches(f) && !FORGET.matches(f)) return null
                val note = notes.all().find { it.id == data.toLongOrNull() } ?: return null
                notes.delete(note.id)
                return Reply(if (pt) "Esqueci: \"${note.text}\"." else "Forgotten: \"${note.text}\".", lang)
            }
            Topic.REMINDER, Topic.CLOCK -> {
                val undo = UNDO.matches(f)
                val rest = CHANGE.find(fold(input))!!.let { input.substring(it.range.last + 1) }.trim(' ', '.', '!', '?')
                val w = WhenParser(rest, now).parse()
                val change = w.rest.isBlank() && (w.time ?: w.date ?: w.duration) != null
                if (!undo && !change) return null
                if (topic == Topic.CLOCK) {
                    about(Topic.CLOCK, data)
                    return Reply(if (pt) "Isso fica no relógio do celular. Abri para você ${if (undo) "cancelar" else "mudar"}." else "That lives in your clock app. I opened it so you can ${if (undo) "cancel" else "change"} it.",
                        lang, Intent(data), if (pt) "Abra o relógio do celular para fazer isso." else "Open your clock app to do that.")
                }
                val ids = data.split(',').mapNotNull(String::toLongOrNull)
                val mine = reminders.all().filter { it.id in ids }
                val old = mine.firstOrNull() ?: return null
                if (undo) {
                    mine.forEach { reminders.delete(it.id) }
                    return Reply(if (pt) "Cancelei o lembrete: ${old.text}." else "I cancelled the reminder: ${old.text}.", lang)
                }
                if (w.times.size > 1 && w.duration == null) return retime(mine, w, lang, now)
                if (mine.size > 1) about(Topic.REMINDER, data)
                if (mine.size > 1) return Reply(if (pt) "Esse lembrete tem mais de um horário. Apague no menu e peça de novo." else "That reminder has more than one time. Delete it in the menu and ask again.", lang)
                // "8 da noite" e depois "muda para às 9": continua sendo de noite
                val time = Edits.time(w, old.at.toLocalTime())
                val at = when {
                    w.duration != null -> now.plus(w.duration)
                    old.days.isNotEmpty() && w.date == null -> nextOccurrence(time, old.days, now)
                    else -> (w.date ?: old.at.toLocalDate()).atTime(time)
                }
                if (w.badDate || at <= now) { about(Topic.REMINDER, data); return Reply(talker.say(Say.PASSED, lang), lang) }
                val days = if (w.date == null && w.duration == null) old.days else emptySet()
                val new = reminders.add(old.text, at, days)
                reminders.delete(old.id)
                about(Topic.REMINDER, "${new.id}")
                return Reply(if (pt) "Mudei para ${moment(at, days, lang, now)}: ${old.text}" else "Changed to ${moment(at, days, lang, now)}: ${old.text}", lang, needsNotifications = true)
            }
            Topic.WEATHER -> {
                if (last?.city == null) return null
                val linked = Regex("^(?:e|mas|and) ").find(fold(input.trim()))
                val rest = input.trim().substring(linked?.range?.last?.plus(1) ?: 0)
                if (linked == null && rest.split(' ').size > 3 || NEW_QUESTION.containsMatchIn(fold(rest)) || Weather.matches(rest)) return null
                val city = Weather.cityIn(rest)
                if (Weather.timeCity(last.text) != null) return city?.let { ask(Question(if (pt) "que horas são em $it" else "what time is it in $it", city = it), lang) }
                if (Weather.hasDay(rest, now)) return ask(Question((if (pt) "como vai estar o tempo " else "weather ") + rest, city = city ?: last.city), lang)
                return city?.let { ask(Question(last.text, city = it), lang) }
            }
            Topic.SEARCH -> return last?.let { FollowUp.complete(it.text, input) }?.let { ask(Question(it), lang) }
            else -> return null
        }
    }

    private fun example(missing: Missing, lang: Lang): String {
        val pt = lang == Lang.PT
        return when (missing) {
            Missing.REMINDER_TIME -> if (pt) "Diga quando, por exemplo \"amanhã às 9\"." else "Say when, for example \"tomorrow at 9\"."
            Missing.REMINDER_TEXT -> if (pt) "Diga do que devo lembrar." else "Say what to remind you about."
            Missing.ALARM_TIME -> if (pt) "Diga a hora, por exemplo \"às 7\"." else "Say the time, for example \"at 7\"."
            Missing.DAY_PART -> if (pt) "Diga \"da manhã\" ou \"da tarde\"." else "Say \"in the morning\" or \"in the afternoon\"."
            Missing.TIMER_LENGTH -> if (pt) "Diga o tempo, por exemplo \"10 minutos\"." else "Say how long, for example \"10 minutes\"."
        }
    }

    /** Junta a resposta de "da manhã ou da tarde?" ao pedido. "15h" também responde. */
    private fun withPart(waiting: String, input: String, now: LocalDateTime): String {
        val f = fold(input)
        val asked = WhenParser(waiting, now).parse(alarm = true).time
        val said = WhenParser(input, now).parse(alarm = true)
        val afternoon = when {
            Regex("\\b(?:tarde|afternoon|pm)\\b").containsMatchIn(f) -> true
            Regex("\\b(?:manha|madrugada|noite|morning|night|am)\\b").containsMatchIn(f) -> false
            said.time != null && asked != null && !said.ambiguous && said.time.hour % 12 == asked.hour -> said.time.hour >= 12
            else -> return "$waiting $input"
        }
        val pt = detectLang(waiting, prefs.lang) == Lang.PT
        return waiting.trimEnd('.', '!', '?', ',', ' ') + if (afternoon) (if (pt) " pela tarde" else " in the afternoon") else if (pt) " pela manhã" else " in the morning"
    }

    /** "hoje às 19:00 e amanhã às 07:00" */
    private fun moments(command: Command.RemindAt, lang: Lang, now: LocalDateTime): String {
        val and = if (lang == Lang.PT) " e " else " and "
        if (command.days.isNotEmpty()) return moment(command.moments[0], command.days, lang, now, command.moments.map { it.toLocalTime() })
        return command.moments.groupBy { it.toLocalDate() }.values.map { same -> moment(same[0], emptySet(), lang, now, same.map { it.toLocalTime() }) }
            .let { if (it.size == 1) it[0] else it.dropLast(1).joinToString(", ") + and + it.last() }
    }

    /** A pessoa deixou a pergunta da AQUILA de lado e falou de outra coisa? */
    private fun changesSubject(input: String): Boolean {
        val f = fold(input).trim()
        return '?' in f || NEW_QUESTION.containsMatchIn(f) || SEARCH.containsMatchIn(f) || AGAIN.matches(f) || Weather.matches(input) || Talk.isChat(input) || f.split(' ').size > 7
    }

    private fun question(said: String, lang: Lang, chatting: Boolean): Reply {
        val input = Talk.withoutGreeting(said)
        val f = fold(input).trimEnd('.', '!', '?', ' ')
        if (AGAIN.matches(f)) {
            val last = lastQuestion ?: return Reply(talker.say(Say.SEARCH_WHAT, lang), lang)
            return ask(Question(last.text, fresh = true, city = last.city), detectLang(last.text, lang))
        }
        Weather.timeCity(input)?.let { return ask(Question(input, city = it), lang) }
        // "está frio demais" é comentário; "está frio hoje" ainda pede a previsão
        if (lang == Lang.PT && COMMENT.containsMatchIn(f) && SmallTalk.opens(input)) return chat(input, lang)
        if (Weather.matches(input)) {
            if (Weather.unclearDay(input)) return Reply(
                if (lang == Lang.PT) "Não sei em que dia isso cai. Peça pela data, por exemplo \"vai chover no dia 5?\"." else "I don't know which day that is. Ask with a date, for example \"will it rain on Friday?\".", lang)
            val home = if (Weather.cityIn(input) == null && prefs.city == null) Memory.home(notes.all()) else null
            if (home != null) return ask(Question(input, city = home, newCity = true), lang)
            val city = Weather.cityIn(input) ?: prefs.city
            if (city == null) {
                pendingWeather = input
                return Reply(talker.say(Say.WHICH_CITY, lang), lang, asks = true)
            }
            return ask(Question(input, city = city), lang)
        }
        val search = SEARCH.find(f)
        if (search == null && UNDO.matches(f)) return Reply(if (lang == Lang.PT) "Não tenho nada para cancelar agora. Para apagar um lembrete, diga o nome dele, como \"cancela o dentista\"." else "I have nothing to cancel right now. To delete a reminder, say its name, like \"cancel the dentist\".", lang)
        if (search == null && MORE.matches(f)) return Reply(if (lang == Lang.PT) "Mais o quê? Diga, por exemplo, \"conta uma piada\"." else "More of what? Say, for example, \"tell me a joke\".", lang)
        if (search != null) return ask(Question(input.substring(search.range.last + 1), fresh = true), lang)
        if (lang == Lang.PT && (SmallTalk.opens(input) || thread != null && Conversation.continues(input) || Conversation.tells(input))) return chat(input, lang)
        return when (Sorter.kind(input, chatting)) {
            // conversa não vira o assunto do "pesquisa de novo"
            Kind.CHAT -> chat(input, lang)
            Kind.SEARCH -> ask(Question(input, aside = Memory.aside(input, notes.all())), lang)
            Kind.UNSURE -> {
                if (input.none(Char::isLetterOrDigit)) return Reply(if (lang == Lang.PT) "Não entendi. Pode repetir?" else "I didn't get that. Could you repeat?", lang)
                offer = (if (lang == Lang.PT) "pesquisa " else "search ") + input
                Reply(if (lang == Lang.PT) "Não sei se entendi. Quer que eu pesquise \"$input\"?" else "I'm not sure I understood. Should I search for \"$input\"?", lang, asks = true)
            }
        }
    }

    private fun ask(question: Question, lang: Lang): Reply {
        lastQuestion = question
        about(if (question.city != null) Topic.WEATHER else Topic.SEARCH)
        val habit = question.city?.takeIf { Weather.timeCity(question.text) == null }?.let { city ->
            if (lang == Lang.PT) Habit(HabitKind.WEATHER, "Tempo em $city", "previsão do tempo em $city") else Habit(HabitKind.WEATHER, "Weather in $city", "weather in $city")
        }
        return Reply("", lang, question = question, habit = habit)
    }

    private fun run(command: Command, input: String, lang: Lang, now: LocalDateTime): Reply {
        fun say(pt: String, en: String) = if (lang == Lang.PT) pt else en
        fun reply(pt: String, en: String) = Reply(say(pt, en), lang)
        when (command) {
            is Command.SetAlarm -> about(Topic.CLOCK, AlarmClock.ACTION_SHOW_ALARMS)
            is Command.SetTimer -> about(Topic.CLOCK, AlarmClock.ACTION_SHOW_TIMERS)
            is Command.PlayMusic, Command.PlayFavorite, is Command.Media -> about(Topic.MUSIC)
            is Command.Greet -> when (command.kind) {
                Courtesy.JOKE -> about(Topic.JOKE)
                Courtesy.SAD, Courtesy.TIRED, Courtesy.HAPPY, Courtesy.DAY, Courtesy.HOW_ARE_YOU -> {
                    about(Topic.CHAT, input)
                    thread = Conversation.Thread(when (command.kind) { Courtesy.SAD -> Theme.SAD; Courtesy.TIRED -> Theme.TIRED; Courtesy.HAPPY -> Theme.GOOD; else -> Theme.LIGHT })
                }
                else -> {}
            }
            else -> {}
        }
        return when (command) {
            is Command.Greet -> greet(command.kind, fold(input), lang, now)
            is Command.OpenApp -> openApp(command.name, lang)
            is Command.PlayMusic -> play(command, lang)
            Command.PlayFavorite -> {
                val favorite = habits.suggest(now, 1, HabitKind.MUSIC).firstOrNull()?.let { CommandParser(now).parse(it.phrase) as? Command.PlayMusic }
                if (favorite == null) Reply(talker.say(Say.NO_FAVORITE, lang), lang)
                else play(favorite, lang)
            }
            Command.TellHabits -> {
                val all = if (prefs.learn) habits.all().filter { it.times.size >= 2 }.take(6) else emptyList()
                val told = notes.all()
                when {
                    told.isNotEmpty() -> Reply(
                        say("Você me contou:", "You told me:") + told.take(8).joinToString("") { "\n• ${it.text}" } + (if (told.size > 8) say("\nE mais ${told.size - 8}, no menu.", "\nAnd ${told.size - 8} more, in the menu.") else "") +
                            (if (all.isEmpty()) "" else say("\nO que você mais pede:", "\nWhat you ask for most:") + all.joinToString("") { "\n• ${it.habit.label}, ${it.times.size}x" }) +
                            say("\nIsso fica só neste celular. Para apagar, abra o menu.", "\nThis stays on this phone. To delete it, open the menu."),
                        lang,
                    )
                    !prefs.learn -> reply("O aprendizado está desligado no menu.", "Learning is turned off in the menu.")
                    all.isEmpty() -> reply("Ainda não aprendi nada. Anoto o que você abre, ouve e pede, só neste celular.", "I haven't learned anything yet. I note what you open, play and ask for, only on this phone.")
                    else -> Reply(
                        say("O que você mais pede:", "What you ask for most:") + all.joinToString("") { "\n• ${it.habit.label}, ${it.times.size}x" } +
                            say("\nIsso fica só neste celular. Para apagar, abra o menu.", "\nThis stays on this phone. To delete it, open the menu."),
                        lang,
                    )
                }
            }
            is Command.TellDay -> {
                about(Topic.DAY)
                val known = notes.all()
                val start = GREETINGS.entries.firstOrNull { fold(input).trim().removePrefix("aquila").trim(' ', ',').startsWith(it.key) }?.let { "${it.value}! " }.orEmpty()
                val told = start + Day.tell(command.day, now, lang, reminders.all(), known, nextAlarm())
                val city = prefs.city ?: Memory.home(known)
                when {
                    // a previsão vai até 7 dias e precisa da internet
                    prefs.localOnly || command.day > now.toLocalDate().plusDays(6) -> Reply(told, lang)
                    city == null -> Reply(told + say("\nPara eu incluir o tempo, diga \"lembra que eu moro em\" e a sua cidade.", "\nTo include the weather, ask me for the forecast and say your city."), lang)
                    else -> {
                        val day = when (command.day) {
                            now.toLocalDate() -> say("hoje", "today")
                            now.toLocalDate().plusDays(1) -> say("amanhã", "tomorrow")
                            else -> say("dia ${command.day.dayOfMonth}/${command.day.monthValue}", "on " + command.day.dayOfWeek.getDisplayName(TextStyle.FULL, locale(lang)))
                        }
                        Reply("", lang, question = Question(say("previsão do tempo $day", "weather $day"), city = city, newCity = prefs.city == null, lead = told))
                    }
                }
            }
            is Command.Remember -> if (Memory.isSecret(command.text)) reply("Senhas e códigos eu prefiro não guardar, para a sua segurança. Use um gerenciador de senhas.", "I'd rather not keep passwords or codes, for your safety. Use a password manager.") else {
                val old = notes.add(command.text, now)
                // quem mudou de cidade quer a previsão da nova
                if (old != null && prefs.city != null && Memory.home(listOf(old))?.let(::fold) == fold(prefs.city!!)) prefs.city = null
                about(Topic.NOTE, notes.all().first().id.toString())
                val extra = if (Memory.hasDate(command.text)) say(" Se quiser um aviso no dia, me peça um lembrete.", " If you want a heads-up on the day, ask me for a reminder.") else ""
                Reply((if (old == null) say("Guardei: \"${command.text}\".", "Got it: \"${command.text}\".") else say("Atualizei: \"${command.text}\". Antes era \"${old.text}\".", "Updated: \"${command.text}\". It was \"${old.text}\".")) + extra, lang)
            }
            is Command.Forget -> {
                val note = Memory.match(command.text, notes.all())
                if (note == null) reply("Não tenho isso guardado. No menu dá para ver tudo o que você me contou.", "I don't have that saved. The menu shows everything you told me.")
                else { notes.delete(note.id); reply("Esqueci: \"${note.text}\".", "Forgotten: \"${note.text}\".") }
            }
            is Command.Media -> {
                val (code, said) = when (command.key) {
                    MediaKey.PAUSE -> KeyEvent.KEYCODE_MEDIA_PAUSE to Say.PAUSED
                    MediaKey.RESUME -> KeyEvent.KEYCODE_MEDIA_PLAY to Say.RESUMED
                    MediaKey.NEXT -> KeyEvent.KEYCODE_MEDIA_NEXT to Say.NEXT
                    MediaKey.PREVIOUS -> KeyEvent.KEYCODE_MEDIA_PREVIOUS to Say.PREVIOUS
                }
                val audio = context.getSystemService(AudioManager::class.java)
                audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, code))
                audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, code))
                Reply(talker.say(said, lang), lang)
            }
            is Command.SetAlarm -> Reply(
                talker.say(Say.ALARM, lang, moment(command.at, command.days, lang, now)) + command.then?.let { next ->
                    offer = next
                    val time = Regex("\\d\\d:\\d\\d").find(next)!!.value
                    say(" Crio também o das $time?", " Should I also set the one at $time?")
                }.orEmpty(),
                lang,
                Intent(AlarmClock.ACTION_SET_ALARM)
                    .putExtra(AlarmClock.EXTRA_HOUR, command.at.hour)
                    .putExtra(AlarmClock.EXTRA_MINUTES, command.at.minute)
                    .putExtra(AlarmClock.EXTRA_SKIP_UI, true)
                    .apply {
                        // o relógio conta os dias a partir de domingo = 1
                        if (command.days.isNotEmpty()) putExtra(AlarmClock.EXTRA_DAYS, ArrayList(command.days.map { it.value % 7 + 1 }))
                    },
                say("Não consegui criar o alarme no relógio do celular.", "I couldn't create the alarm in your clock app."),
                asks = command.then != null,
                // o repetido toca sozinho: não há o que sugerir
                habit = if (command.days.isNotEmpty()) null else command.at.format(HOUR).let { h ->
                    if (lang == Lang.PT) Habit(HabitKind.CLOCK, "Alarme às $h", "alarme às $h") else Habit(HabitKind.CLOCK, "Alarm at $h", "alarm at $h")
                },
            )
            is Command.SetTimer -> Reply(
                talker.say(Say.TIMER, lang, length(command.seconds, lang)),
                lang,
                Intent(AlarmClock.ACTION_SET_TIMER)
                    .putExtra(AlarmClock.EXTRA_LENGTH, command.seconds)
                    .putExtra(AlarmClock.EXTRA_SKIP_UI, true),
                say("Não consegui criar o timer no relógio do celular.", "I couldn't create the timer in your clock app."),
                habit = Habit(HabitKind.CLOCK, say("Timer de ${length(command.seconds, lang)}", "${length(command.seconds, lang)} timer"), input),
            )
            is Command.Remind -> {
                about(Topic.REMINDER, "${reminders.add(command.text, command.at, command.days).id}")
                val moment = moment(command.at, command.days, lang, now)
                Reply(talker.say(Say.REMIND, lang, moment, command.text), lang, needsNotifications = true)
            }
            is Command.RemindAt -> {
                about(Topic.REMINDER, command.moments.map { reminders.add(command.text, it, command.days).id }.joinToString(","))
                Reply(talker.say(Say.REMIND, lang, moments(command, lang, now), command.text), lang, needsNotifications = true)
            }
            is Command.RemindEvery -> {
                val everyDay = DayOfWeek.entries.toSet()
                about(Topic.REMINDER, command.times.map { reminders.add(command.text, nextOccurrence(it, everyDay, now), everyDay).id }.joinToString(","))
                val moment = moment(now, everyDay, lang, now, command.times)
                Reply(say("Vou lembrar $moment: ${command.text}\nPara parar, apague no menu.", "I'll remind you $moment: ${command.text}\nTo stop, delete it in the menu."),
                    lang, needsNotifications = true)
            }
            Command.RepeatUnsupported -> reply(
                "Ainda não sei repetir assim. Consigo todo dia, em dias da semana ou a cada 2, 3, 4, 6, 8, 12 ou 24 horas, sempre como lembrete.",
                "I can't repeat like that yet. I can do every day, days of the week, or every 2, 3, 4, 6, 8, 12 or 24 hours, always as a reminder.",
            )
            Command.BadDate -> reply("Essa data não existe ou já passou. Diga outra.", "That date doesn't exist or has already passed. Try another one.")
            is Command.Ask -> {
                pending = input
                val question = when (command.missing) {
                    Missing.REMINDER_TIME -> Say.WHEN
                    Missing.REMINDER_TEXT -> Say.WHAT
                    Missing.ALARM_TIME -> Say.ALARM_TIME
                    Missing.TIMER_LENGTH -> Say.HOW_LONG
                    Missing.DAY_PART -> Say.DAY_PART
                }
                val hour = if (command.missing != Missing.DAY_PART) "" else WhenParser(input, now).parse(alarm = true).time!!.let {
                    (if (lang == Lang.EN) "" else if (it.hour == 1) "À " else "Às ") + it.hour + if (it.minute == 0) "" else ":%02d".format(it.minute)
                }
                Reply(talker.say(question, lang, hour), lang, asks = true)
            }
            Command.TimeHasPassed -> Reply(talker.say(Say.PASSED, lang), lang)
            Command.AlarmTooFar -> reply(
                "O relógio do celular só aceita alarme para as próximas 24 horas. Para outro dia, peça um lembrete.",
                "Your clock app only takes alarms for the next 24 hours. For another day, ask me for a reminder.",
            )
            Command.TimerTooLong -> reply(
                "O timer vai até 24 horas. Para mais tempo, peça um lembrete.",
                "Timers go up to 24 hours. For longer, ask me for a reminder.",
            )
            Command.ListReminders -> {
                val all = reminders.all()
                if (all.isEmpty()) Reply(talker.say(Say.NO_REMINDERS, lang), lang)
                else Reply(
                    say("Seus lembretes:", "Your reminders:") +
                        Reminders.together(all).joinToString("") { same ->
                            val it = same[0]
                            "\n• ${it.text}, ${if (it.missed(now)) say("não avisado: ", "missed: ") else ""}${moment(it.at, it.days, lang, now, same.map { r -> r.at.toLocalTime() })}"
                        } +
                        all[0].text.replaceFirstChar(Char::lowercase).let { say("\nPara apagar, diga \"apaga o lembrete de $it\". Para mudar, \"muda $it para as 9\".", "\nTo delete one, say \"delete the reminder to $it\". To change it, \"move $it to 9 am\".") },
                    lang,
                )
            }
            Command.NextAlarm -> {
                val next = nextAlarm()
                if (next == null) reply("Não há nenhum alarme ligado no celular.", "No alarms are set on this phone.")
                else reply("O próximo alarme é ${moment(next, emptySet(), lang, now)}.", "Your next alarm is ${moment(next, emptySet(), lang, now)}.")
            }
            Command.TellTime -> Reply(talker.say(Say.TIME, lang, now.format(HOUR)), lang)
            Command.TellDate -> {
                val locale = locale(lang)
                val day = now.dayOfWeek.getDisplayName(TextStyle.FULL, locale)
                val month = now.month.getDisplayName(TextStyle.FULL, locale)
                reply("Hoje é $day, ${now.dayOfMonth} de $month de ${now.year}.", "Today is $day, $month ${now.dayOfMonth}, ${now.year}.")
            }
            Command.Unsupported -> Reply(talker.say(Say.UNSUPPORTED, lang), lang)
            Command.Help -> reply("Eu posso:\n$EXAMPLES_PT", "I can:\n$EXAMPLES_EN")
        }
    }

    private fun nextAlarm() = context.getSystemService(AlarmManager::class.java).nextAlarmClock?.triggerTime
        ?.let { LocalDateTime.ofInstant(Instant.ofEpochMilli(it), ZoneId.systemDefault()) }

    private fun greet(kind: Courtesy, f: String, usual: Lang, now: LocalDateTime): Reply {
        val lang = when {
            ENGLISH.containsMatchIn(f) -> Lang.EN
            f.trim(' ', '.', '!', '?') in setOf("aquila", "ok", "okay") -> usual
            else -> Lang.PT
        }
        val pt = lang == Lang.PT
        val said = when (kind) {
            Courtesy.HELLO -> {
                val start = GREETINGS.entries.firstOrNull { it.key in f }?.value ?: when (prefs.style?.tone) {
                    Tone.CASUAL -> if (pt) "E aí" else "Hey"
                    Tone.FORMAL -> when (now.hour) {
                        in 5..11 -> if (pt) "Bom dia" else "Good morning"
                        in 12..17 -> if (pt) "Boa tarde" else "Good afternoon"
                        else -> if (pt) "Boa noite" else "Good evening"
                    }
                    else -> if (pt) "Oi" else "Hi"
                }
                talker.say(Say.HELLO, lang, start)
            }
            Courtesy.HOW_ARE_YOU -> talker.say(Say.HOW_ARE_YOU, lang)
            Courtesy.DAY -> talker.say(Say.DAY, lang)
            Courtesy.THANKS -> talker.say(Say.THANKS, lang)
            Courtesy.BYE -> talker.say(Say.BYE, lang)
            Courtesy.OK -> talker.say(Say.OK, lang)
            Courtesy.WHO -> talker.say(Say.WHO, lang)
            Courtesy.TIRED -> talker.say(Say.TIRED, lang)
            Courtesy.SAD -> talker.say(Say.SAD, lang)
            Courtesy.HAPPY -> talker.say(Say.HAPPY, lang)
            Courtesy.JOKE -> talker.joke(lang)
            Courtesy.CRISIS -> Lines.crisis(lang)
            Courtesy.URGENT -> Lines.urgent(lang)
        }
        if (kind == Courtesy.TIRED || kind == Courtesy.SAD) offer = when {
            "timer" in said -> if (pt) "cria um timer" else "set a timer"
            "música" in said -> "toca música"
            "music" in said -> "play music"
            else -> null
        }
        return Reply(said, lang, asks = offer != null)
    }

    fun installedApps() = launchers { true }

    /** Ler o nome de cada aplicativo é o que demora: [wanted] escolhe antes. */
    private fun launchers(wanted: (String) -> Boolean): List<InstalledApp> {
        val pm = context.packageManager
        return pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
            .filter { it.activityInfo.packageName != context.packageName && wanted(it.activityInfo.packageName) }
            .map { InstalledApp(it.loadLabel(pm).toString(), it.activityInfo.packageName, ComponentName(it.activityInfo.packageName, it.activityInfo.name)) }
    }

    /** Aplicativos que aceitam o pedido "toque isto". */
    fun musicApps(): List<InstalledApp> {
        val able = context.packageManager.queryIntentActivities(Intent(MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH), 0)
            .map { it.activityInfo.packageName }.toSet()
        return launchers { it in able }.distinctBy { it.packageName }.sortedBy { it.label }
    }

    private fun launch(app: InstalledApp) = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        .setComponent(app.component).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)

    private fun findApp(name: String): InstalledApp? {
        val apps = installedApps()
        return NICKNAMES[fold(name)]?.let { pkg -> apps.find { it.packageName == pkg } } ?: bestMatch(name, apps.map { it.label })?.let { apps[it] }
    }

    private fun openApp(name: String, lang: Lang): Reply {
        val app = findApp(name)
        val pt = lang == Lang.PT
        return if (app == null) Reply(talker.say(Say.NO_APP, lang, name), lang)
        else Reply(
            talker.say(Say.OPENING, lang, app.label), lang, launch(app),
            if (pt) "Não consegui abrir ${app.label}." else "I couldn't open ${app.label}.",
            habit = Habit(HabitKind.APP, app.label, if (pt) "abre ${app.label}" else "open ${app.label}"),
        )
    }

    private fun play(command: Command.PlayMusic, lang: Lang): Reply {
        val pt = lang == Lang.PT
        val able = musicApps()
        val app = if (command.app != null) {
            val wanted = MUSIC_PACKAGES[command.app]
            launchers { it == wanted }.firstOrNull()
                ?: able.find { fold(it.label) == command.app }
                ?: return Reply(if (pt) "Não encontrei esse aplicativo de música no celular." else "I couldn't find that music app on this phone.", lang)
        } else {
            able.find { it.packageName == prefs.musicApp }
                ?: PREFERRED.firstNotNullOfOrNull { pkg -> able.find { it.packageName == pkg } }
                ?: able.firstOrNull()
                ?: return Reply(if (pt) "Não encontrei um aplicativo de música que aceite pedidos." else "I couldn't find a music app that takes requests.", lang)
        }
        val habit = command.query?.let { music ->
            val where = command.app?.let { if (pt) " no $it" else " on $it" }.orEmpty()
            Habit(HabitKind.MUSIC, music, (if (pt) "toca " else "play ") + music + where)
        }
        val what = command.query ?: if (pt) "música" else "music"
        val failure = if (pt) "O ${app.label} não aceitou o pedido." else "${app.label} didn't accept the request."
        val intent = when {
            app.packageName in able.map { it.packageName } -> Intent(MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH)
                .putExtra(MediaStore.EXTRA_MEDIA_FOCUS, "vnd.android.cursor.item/*")
                .putExtra(SearchManager.QUERY, command.query.orEmpty())
            command.query != null -> Intent(Intent.ACTION_SEARCH).putExtra(SearchManager.QUERY, command.query)
            else -> return Reply(talker.say(Say.OPENING, lang, app.label), lang, launch(app), failure)
        }.setPackage(app.packageName).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        // quem toca é o outro aplicativo: aqui só dá para dizer que o pedido foi feito
        return Reply(talker.say(Say.MUSIC, lang, what, app.label), lang, intent, failure, habit = habit)
    }

    companion object {
        private val HOUR = DateTimeFormatter.ofPattern("HH:mm")
        private const val EXAMPLES_PT = "• abrir aplicativos: \"abre o WhatsApp\"\n• tocar música: \"toca Djavan\", \"pausa\", \"próxima\"\n" +
            "• alarme e timer: \"me acorda às 7\", \"timer de 10 minutos\"\n• guardar o que você contar: \"lembra que eu não como carne\"\n• lembretes: \"me lembra de pagar a conta amanhã às 9\"\n• mudar ou apagar lembretes: \"muda o remédio para as 9\", \"cancela o dentista\"\n• dizer a hora e a data\n• resumir o seu dia: \"como está meu dia?\"\n• responder perguntas: \"quem inventou o telefone?\", \"vai chover amanhã?\""
        private const val EXAMPLES_EN = "• open apps: \"open WhatsApp\"\n• play music: \"play Coldplay\", \"pause\", \"next\"\n" +
            "• alarms and timers: \"wake me up at 7\", \"set a timer for 10 minutes\"\n• keep what you tell me: \"remember that I don't eat meat\"\n• reminders: \"remind me to call mom tomorrow at 9\"\n• change or delete reminders: \"move the dentist to 10 am\", \"delete the reminder to call mom\"\n• tell the time and date\n• sum up your day: \"how is my day?\"\n• answer questions: \"who invented the telephone?\", \"will it rain tomorrow?\""

        private val SPACES = Regex("\\s+")
        private val CANCEL = Regex(
            "(?:(?:nao|ah|ok|entao|no) )*(?:cancel(?:a|ar|e)?|deix[ae](?: isso)?(?: (?:pra|para) la| quieto)?|esquec[ae](?: isso)?|nao precis[ao](?: mais)?|nao quero(?: mais)?|desist[oi]\\w*|nada|nao|" +
                "never ?mind|forget it|no|stop)(?: (?:aquila|obrigad[oa]|por favor|thanks|please))?",
        )
        private val MORE = Regex(
            "(?:e )?(?:(?:me )?(?:conta|conte|fala|fale|manda|diz|quero|toca) )?(?:mais (?:uma?|outr[ao])|outr[ao]|de novo|another(?: one)?|one more)(?: (?:uma?|vez|piada|curiosidade|historia|musica|por favor|please))*",
        )
        private val REPEAT = Regex("(?:(?:pode|voce pode) )?(?:repet[ei]\\w*|fala de novo|diz de novo|say (?:it|that) again|repeat)(?: (?:isso|por favor|please|that))*")
        private val UNDO = Regex(
            "(?:(?:nao|ah|ei|entao|melhor) )*(?:cancel\\w*|apag\\w*|desfa[zc]\\w*|desmarc\\w*|remov\\w*|exclu\\w*|tir[ae]|delet\\w*|undo)(?: (?:isso|esse|este|o|ele|meu|ultimo|lembrete|alarme|timer|it|that|the|reminder|alarm|aquila|por favor|please))*",
        )
        private val FORGET = Regex("(?:(?:nao|ah|ei|entao) )*(?:pode )?(?:esque[cs][ae]r?|forget)(?: (?:isso|disso|essa|it|that|por favor|please))*")
        private val CHANGE = Regex(
            "^\\s*(?:(?:nao|ah|ei|entao|na verdade|melhor|quer dizer|desculpa|aquila|e)[, ]+)*(?:(?:mud[ae]r?|troc[ae]r?|troque|coloc[ae]r?|coloque|bot[ae]|poe|pass[ae]r?|alter[ae]r?|adi[ae]r?|remarc[ae]r?|remarque|change|move|make)" +
                "(?: (?:isso|ele|esse|o|lembrete|alarme|timer|it|that|the|reminder))*\\s+)?(?:(?:para|pra|pro|to) (?=a?s |[oa] |\\D))?",
        )
        private val YES = Regex("(?:(?:sim|quero|pode(?: ser)?|claro|aceito|isso|bora|manda|coloca|toca|com certeza|por favor|yes|yeah|yep|sure|please|ok|okay|go ahead)(?: |$))+(?:sim|obrigad[oa]|aquila|thanks)?")
        private val COMMENT = Regex("^(?:que|nossa|ai)\\b|\\bdemais$|\\bmuito (?:calor|frio)\\b")
        private val LOOSE = setOf("sim", "nao", "yes", "no", "nope")
        private val NEW_QUESTION = Regex("^(?:quem|qual|quais|quando|onde|quanto|quantos|quantas|por ?que|o que|como|me (?:diz|diga|fala|conta|explica)|who|what|when|where|how|why|which)\\b")
        private val AGAIN = Regex("(?:pesquis[ae]r?|procur[ae]r?|busc[ae]r?|busque|atualiz[ae]r?|search|refresh|look it up)(?: isso| this| it)?(?: de novo| novamente| outra vez| again)?")
        private val SEARCH = Regex("^(?:(?:pesquis[ae]r?|procur[ae]r?|busc[ae]r?|busque)\\s+(?:na internet\\s+)?(?:(?:sobre|por)\\s+)?|(?:search|look up|google)\\s+(?:the web\\s+)?(?:for\\s+)?)(?=\\S)")

        private val ENGLISH = Regex("\\b(?:hey|hi|hello|good|how|what|thanks?|bye|goodbye|see|who|are|your?|joke|laugh|i'?m|am|i|never|got|cool|great|al(?:l )?right|die|myself|my|don'?t)\\b")
        private val GREETINGS = mapOf(
            "bom dia" to "Bom dia", "boa tarde" to "Boa tarde", "boa noite" to "Boa noite",
            "good morning" to "Good morning", "good afternoon" to "Good afternoon", "good evening" to "Good evening",
        )

        private val NICKNAMES = mapOf(
            "zap" to "com.whatsapp", "zapzap" to "com.whatsapp", "whats" to "com.whatsapp", "insta" to "com.instagram.android",
            "face" to "com.facebook.katana", "navegador" to "com.android.chrome", "browser" to "com.android.chrome",
            "configuracoes" to "com.android.settings", "ajustes" to "com.android.settings", "settings" to "com.android.settings",
        )
        private val MUSIC_PACKAGES = mapOf(
            "spotify" to "com.spotify.music", "youtube music" to "com.google.android.apps.youtube.music",
            "youtube" to "com.google.android.youtube", "deezer" to "deezer.android.app", "amazon music" to "com.amazon.mp3",
            "apple music" to "com.apple.android.music", "tidal" to "com.aspiro.tidal", "soundcloud" to "com.soundcloud.android",
            "samsung music" to "com.sec.android.app.music",
        )
        private val PREFERRED = listOf("com.spotify.music", "com.google.android.apps.youtube.music", "deezer.android.app")

        fun locale(lang: Lang): Locale = if (lang == Lang.PT) Locale.forLanguageTag("pt-BR") else Locale.US

        fun moment(at: LocalDateTime, days: Set<DayOfWeek>, lang: Lang, now: LocalDateTime, times: List<LocalTime> = listOf(at.toLocalTime())): String {
            val pt = lang == Lang.PT
            fun name(day: DayOfWeek) = day.getDisplayName(TextStyle.FULL, locale(lang)).removeSuffix("-feira")
            val date = at.toLocalDate()
            val day = when {
                days.size == 7 -> if (pt) "todo dia" else "every day"
                days.isNotEmpty() -> (if (pt) "toda semana: " else "every ") + days.sorted().joinToString(", ", transform = ::name)
                date == now.toLocalDate() -> if (pt) "hoje" else "today"
                date == now.toLocalDate().plusDays(1) -> if (pt) "amanhã" else "tomorrow"
                pt -> "${name(at.dayOfWeek)}, ${date.format(DateTimeFormatter.ofPattern("dd/MM"))}"
                else -> "${name(at.dayOfWeek)}, ${date.format(DateTimeFormatter.ofPattern("MMM d", Locale.US))}"
            }
            val hours = times.sorted().map { it.format(HOUR) }
            val list = if (hours.size == 1) hours[0] else hours.dropLast(1).joinToString(", ") + (if (pt) " e " else " and ") + hours.last()
            return "$day ${if (pt) "às" else "at"} $list"
        }

        fun length(seconds: Int, lang: Lang): String {
            val pt = lang == Lang.PT
            fun part(n: Int, one: String, many: String) = if (n == 0) null else "$n ${if (n == 1) one else many}"
            return listOfNotNull(
                part(seconds / 3600, if (pt) "hora" else "hour", if (pt) "horas" else "hours"),
                part(seconds / 60 % 60, if (pt) "minuto" else "minute", if (pt) "minutos" else "minutes"),
                part(seconds % 60, if (pt) "segundo" else "second", if (pt) "segundos" else "seconds"),
            ).joinToString(if (pt) " e " else " and ")
        }
    }
}
