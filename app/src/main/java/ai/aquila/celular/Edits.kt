package ai.aquila.celular

import java.time.DayOfWeek
import java.time.Duration
import java.time.LocalDateTime
import java.time.LocalTime
import kotlin.math.abs

/**
 * Um pedido para apagar ou mudar um lembrete que já existe: "cancela o dentista", "muda o remédio para as 9".
 * Sem a palavra "lembrete" ([explicit]), só vale se houver um lembrete com esse nome.
 */
class Edit(
    val delete: Boolean,
    val explicit: Boolean,
    /** "os lembretes", "todos": todos os que combinam, e não um só */
    val all: Boolean,
    /** O que identifica o lembrete: "do remédio das 8" */
    val name: String,
    /** Para quando mudar: "as 9", "sexta às 10". Nulo quando a pessoa não disse. */
    val target: String? = null,
    /** "adia 30 minutos": quanto somar ao horário de hoje do lembrete */
    val shift: Duration? = null,
)

/** As regras para achar e mudar um lembrete pela conversa, sem IA. Quem mexe no banco é o [Brain]. */
object Edits {
    private const val NOUN = "(?:lembretes?|reminders?)"
    private const val LEAD = "^(?:(?:aquila|por favor|please|entao|agora|ah|ei|ok|nao,)[, ]+)*(?:(?:(?:voce|vc) )?(?:pode|poderia|consegue|quero|queria|da para|da pra|can you|could you)(?: (?:voce|que voce|me))? )?"
    private const val THE = "(?:(?:todos|todas|all|o|a|os|as|meu|minha|meus|minhas|esse|este|aquele|esses|the|my|that) )*"
    private val DELETE = Regex("$LEAD(?:cancel(?:a|ar|e)?|apag(?:a|ar|ue)|delet(?:a|ar|e)|remov(?:a|e|er)|exclu(?:a|i|ir)|desmarc(?:a|ar)|desmarque|tir(?:a|ar|e)|esquec(?:e|er)|esqueca|forget)\\s+($THE)(?:($NOUN)\\b ?)?")
    /** Só com a palavra "lembrete": sem ela, é sobre a luz, o som ou a vida da pessoa. */
    private val DROP = Regex("$LEAD(?:nao (?:preciso|quero)(?: mais)?(?: de| do| dos)?|desativ(?:a|ar|e)|deslig(?:a|ar|ue)|par(?:a|ar|e)|turn off|stop)\\s+$THE($NOUN)\\b ?")
    private val STOP = Regex(
        "$LEAD(?:nao (?:precisa|quero que)(?: mais)?(?: voce)? me (?:lembr|avis)(?:a|ar|e|es)(?: mais)?|nao me (?:lembr|avis)(?:a|ar|e|es) mais|(?:para|parar|pare) de me (?:lembrar|avisar)|(?:stop reminding|don'?t remind) me)(?= |$) ?",
    )
    private val CHANGE = Regex(
        "$LEAD(mud(?:a|ar|e)|troc(?:a|ar)|troque|alter(?:a|ar|e)|pass(?:a|ar|e)|remarc(?:a|ar)|remarque|coloc(?:a|ar)|coloque|bota|botar|joga|jogar|deixa|deixar|poe|ponha|adi(?:a|ar|e)|atras(?:a|ar|e)|adiant(?:a|ar|e)|change|move|reschedule|postpone|delay)\\s+" +
            "(?:(?:a |o |the )?(?:hora|horario|data|dia|time) (?:de |do |da |of )?)?($THE)(?:($NOUN)\\b ?)?",
    )
    private val NEXT_WEEK = Regex("(?:a |na )?(?:semana que vem|proxima semana|outra semana|next week)")
    private val PART = Regex("\\b(?:da|na|de|a) (manha|tarde|noite|madrugada)\\b")
    private val TO = Regex(" (?:para|pra|pro|to|ate) ")
    /** Não são lembretes: o relógio, a luz e as fotos ficam com quem cuida deles. */
    private val OTHER = Regex("^(?:alarmes?|despertador|timer|temporizador|luz|luzes|fotos?|mensagem|mensagens|musicas?|som|tudo|isso|alarms?|lights?|photos?|messages?)\\b")
    private val FILLER = setOf(
        "o", "a", "os", "as", "um", "uma", "de", "do", "da", "dos", "das", "que", "para", "pra", "pro", "em", "no", "na", "com", "e", "eu", "me", "meu", "minha", "meus", "minhas", "todo", "toda", "todos", "todas", "sobre",
        "lembrete", "lembretes", "pedi", "criei", "marquei", "fiz", "tenho", "tinha", "mais", "esse", "este", "aquele", "the", "to", "of", "my", "about", "for", "at", "on", "reminder", "reminders", "all", "lembrar",
    )

    fun read(said: String, now: LocalDateTime): Edit? {
        val text = Talk.withoutGreeting(said).replace(Regex("\\s+"), " ").trim().trimEnd('.', '!', '?', ',', ' ')
            .replace(Regex("(?i)\\bpr[ao]s\\b"), "para as")
            .let { t -> Regex(" (?:por favor|please|pra mim|para mim)$").find(fold(t))?.let { t.substring(0, it.range.first) } ?: t }
        val f = fold(text)
        STOP.find(f)?.let { return Edit(true, true, false, text.substring(it.range.last + 1)) }
        DROP.find(f)?.let { return Edit(true, true, it.groupValues[1].endsWith("s"), text.substring(it.range.last + 1)) }
        DELETE.find(f)?.let { m ->
            val (the, noun) = m.destructured
            val name = text.substring(m.range.last + 1)
            if (noun.isEmpty() && OTHER.containsMatchIn(fold(name))) return null
            return Edit(true, noun.isNotEmpty(), noun.endsWith("s") || noun.isNotEmpty() && Regex("\\b(?:todos|all)\\b").containsMatchIn(the), name)
        }
        val m = CHANGE.find(f) ?: return null
        val verb = m.groupValues[1]; val explicit = m.groupValues[3].isNotEmpty()
        val tail = text.substring(m.range.last + 1)
        if (!explicit && OTHER.containsMatchIn(fold(tail))) return null
        // "muda o lembrete de ligar para a Ana para as 9": vale o "para" que só tem data ou hora depois
        for (to in TO.findAll(" " + fold(tail))) {
            val target = tail.substring(to.range.last)
            if (NEXT_WEEK.matches(fold(target))) return Edit(false, explicit, false, tail.substring(0, maxOf(0, to.range.first - 1)), shift = Duration.ofDays(7))
            if (isWhen(target, now)) return Edit(false, explicit, false, tail.substring(0, maxOf(0, to.range.first - 1)), target)
        }
        if (Regex("^(?:adi|atras|postpone|delay)").containsMatchIn(verb)) {
            val w = WhenParser(tail, now).parse(timer = true)
            val sign = if (verb.startsWith("adiant")) -1L else 1L
            w.duration?.let { return Edit(false, explicit, false, w.rest.replace(Regex(" (?:em|por|mais|in|by|for)$"), ""), shift = it.multipliedBy(sign)) }
        }
        return Edit(false, explicit, false, tail)
    }

    fun isWhen(text: String, now: LocalDateTime) = WhenParser(text, now).parse().let { w ->
        (w.badDate || w.time != null || w.date != null || w.duration != null || w.days.isNotEmpty() || w.part != null) && words(w.rest).isEmpty() && w.interval == null
    }

    private fun words(text: String) = fold(text).split(Regex("[^a-z0-9]+")).filter { it.isNotEmpty() && it !in FILLER }

    private fun same(a: String, b: String) = a == b || a.trimEnd('s') == b.trimEnd('s') && a.length > 2 || a.length > 4 && b.length > 4 && distance(a, b) <= 1

    /** "o das 8" é "o que toca às 8" */
    private fun whenIn(name: String, now: LocalDateTime): When {
        val w = WhenParser(name.replace(Regex("(?i)\\bdas (?=\\d|uma|duas|tr[êe]s|quatro|cinco|seis|sete|oito|nove|dez|onze|doze)"), "às "), now).parse()
        val m = if (w.time == null && w.part == null) PART.find(fold(w.rest)) else null
        val part = when (m?.groupValues?.get(1)) { null -> return w; "manha" -> Part.MORNING; "tarde" -> Part.AFTERNOON; "noite" -> Part.NIGHT; else -> Part.DAWN }
        return When(w.duration, null, false, w.date, w.days, part, w.rest.removeRange(m!!.range).trim())
    }

    private fun inPart(hour: Int, part: Part) = when (part) { Part.DAWN -> hour < 6; Part.MORNING -> hour in 5..11; Part.AFTERNOON -> hour in 12..18; Part.NIGHT -> hour >= 18 }

    /** O pedido diz qual lembrete, pelo nome ou pelo horário? */
    fun names(name: String, now: LocalDateTime) = words(name).isNotEmpty() || whenIn(name, now).let { it.time != null || it.date != null || it.days.isNotEmpty() || it.part != null }

    /** Sem uma palavra do texto do lembrete, "cancela a de amanhã" pode ser outra coisa. */
    fun hasWords(name: String, now: LocalDateTime) = words(whenIn(name, now).rest).isNotEmpty()

    /** Os lembretes que combinam com [name]. Todas as palavras ditas precisam estar no lembrete. */
    fun find(name: String, all: List<Reminder>, now: LocalDateTime): List<Reminder> {
        fun named(words: List<String>, from: List<Reminder>) = from.filter { r -> words(r.text).let { has -> words.all { w -> has.any { same(w, it) } } } }
        words(name).let { if (it.isNotEmpty()) named(it, all).let { found -> if (found.isNotEmpty()) return found } else if (!names(name, now)) return all }
        val w = whenIn(name, now)
        if (w.time == null && w.date == null && w.days.isEmpty() && w.part == null) return emptyList()
        val fits = named(words(w.rest), all).filter { r ->
            (w.date == null || r.at.toLocalDate() == w.date || w.date.dayOfWeek in r.days) && (w.days.isEmpty() || w.days.any { it in r.days }) &&
                (w.time != null || w.part == null || inPart(r.at.hour, w.part))
        }
        if (w.time == null) return fits
        // "das 8", com um às 8 e outro às 20, é o das 8
        return fits.filter { it.at.toLocalTime() in w.times }.ifEmpty { if (w.ambiguous) fits.filter { r -> w.times.any { it.plusHours(12) == r.at.toLocalTime() } } else emptyList() }
    }

    private val ORDINALS = listOf("primeir", "segund", "terceir", "quart", "quint", "sext", "setim", "oitav", "non", "decim")

    /** "o segundo", "2", "último": a posição na lista que a AQUILA mostrou. */
    fun position(said: String, size: Int): Int? {
        val f = fold(said).trim(' ', '.', '!', '?').replace(Regex("^(?:(?:apaga|cancela|muda|e|o|a|numero|the|number|quero|esse) )+"), "")
        val at = when {
            Regex("\\d{1,2}").matches(f) -> f.toInt() - 1
            f in setOf("ultimo", "ultima", "last", "last one") -> size - 1
            f in setOf("um", "one", "first", "first one") -> 0
            f in setOf("dois", "two", "second", "second one") -> 1
            f in setOf("tres", "three", "third", "third one") -> 2
            else -> ORDINALS.indexOfFirst { f == it + "o" || f == it + "a" }
        }
        return at.takeIf { it in 0 until size }
    }

    val ALL = Regex("(?:(?:apaga|cancela|pode apagar) )?(?:todos(?: eles)?|tudo|os dois|as duas|os tres|ambos|all(?: of them)?|both)")
    val YES = Regex("(?:(?:sim|isso|pode|claro|quero|yes|ok)[, ]+)*(?:apag(?:a|ar|ue)|delet(?:a|ar|e)|pode cancelar|sim cancela|delete|remove)(?: (?:sim|ele|eles|isso|todos|tudo|it|them))?")
    /** Parece uma escolha, e não outro assunto. */
    fun isPick(said: String) = '?' !in said && fold(said).trim().let { Regex("^(?:o|a|os|as|do|da|das|de|esse|numero|the|\\d{1,2})\\b").containsMatchIn(it) && it.split(' ').size <= 4 }

    /** "Muda para as 9": de manhã ou de noite? Vale o mais perto do horário que ele tinha. */
    fun time(w: When, old: LocalTime): LocalTime {
        // "amanhã de manhã", para o que era às 15h
        val said = w.time ?: return if (w.part == null || inPart(old.hour, w.part)) old else LocalTime.of(w.part.defaultHour, 0)
        if (!w.ambiguous) return said
        fun far(t: LocalTime) = abs(Duration.between(old, t).toMinutes())
        return listOf(said, said.plusHours(12)).minByOrNull(::far)!!
    }

    /** O novo horário de um lembrete, ou null quando não dá para mudar assim: o que se repete só muda de hora ou de dias. */
    fun moved(old: Reminder, target: String?, shift: Duration?, now: LocalDateTime): Reminder? {
        if (shift != null) return if (old.days.isNotEmpty()) null else old.copy(at = (if (old.missed(now) && !shift.isNegative) now.withSecond(0).withNano(0) else old.at).plus(shift))
        val w = WhenParser(target!!, now).parse()
        val time = time(w, old.at.toLocalTime())
        if (w.days.isNotEmpty()) return old.copy(at = nextOccurrence(time, w.days, now), days = w.days)
        if (old.days.isNotEmpty()) return if (w.date != null || w.duration != null) null else old.copy(at = nextOccurrence(time, old.days, now))
        val today = now.toLocalDate()
        if (w.duration != null) return old.copy(at = if (wholeDays(w.duration) != null) today.plusDays(wholeDays(w.duration)!!).atTime(time) else now.plus(w.duration).withSecond(0).withNano(0))
        val day = w.date ?: old.at.toLocalDate().coerceAtLeast(today)
        // "para as 9", às 10 da manhã, só pode ser à noite
        val at = day.atTime(time).let { if (it <= now && w.ambiguous && day.atTime(w.time!!.plusHours(12)) > now) day.atTime(w.time.plusHours(12)) else it }
        return old.copy(at = at)
    }
}

/** O que a AQUILA espera ouvir sobre os lembretes que mostrou. Cada grupo é um lembrete, com um ou mais horários. */
class EditWait(val step: Step, val groups: List<List<Long>>, val target: String? = null, val shift: Duration? = null) {
    enum class Step { CONFIRM, PICK_DELETE, PICK_CHANGE, WHEN }

    fun save() = listOf(step.name, groups.joinToString(";") { it.joinToString(",") }, target.orEmpty(), shift?.seconds?.toString().orEmpty()).joinToString("|")

    companion object {
        fun load(saved: String?): EditWait? {
            val p = saved?.split('|')?.takeIf { it.size == 4 } ?: return null
            return EditWait(Step.valueOf(p[0]), p[1].split(';').map { g -> g.split(',').map(String::toLong) }, p[2].ifEmpty { null }, p[3].toLongOrNull()?.let(Duration::ofSeconds))
        }
    }
}
