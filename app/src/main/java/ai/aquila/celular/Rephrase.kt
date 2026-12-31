package ai.aquila.celular

import java.time.LocalDateTime

/** [phrase] é o pedido do jeito que o [CommandParser] entende. Sem [sure], a AQUILA confirma antes de fazer. */
class Guess(val phrase: String, val command: Command, val sure: Boolean)

/** Pedidos ditos de outro jeito: "me avisa às 14h da reunião", "tem como abrir o Instagram?", "preciso acordar às 6". */
class Rephrase(private val now: LocalDateTime) {
    private val parser = CommandParser(now)

    fun guess(said: String): Guess? {
        val asked = said.trimEnd().endsWith('?')
        var text = Talk.withoutGreeting(said).trim().trimEnd('.', '!', '?', ',', ' ')
        var soft = false
        POLITE.find(fold(text))?.let { text = text.substring(it.range.last + 1); soft = true }
        WISH.find(fold(text))?.let { m ->
            val verb = VERBS.firstOrNull { m.groupValues[1].startsWith(it.first) } ?: return null
            text = verb.second + text.substring(m.range.last + 1)
        }
        if (text.isEmpty()) return null
        // só mudou o jeito de pedir
        val direct = if (text != said.trim().trimEnd('.', '!', '?', ',', ' ')) parser.parse(text) else null
        if (direct != null && direct !is Command.Greet) {
            if (direct == Command.Unsupported) return if (text.split(' ').size <= 5) Guess(text, direct, true) else null
            // "dá para tocar violão com três dedos?"
            if (soft && direct is Command.PlayMusic && INSTRUMENT.containsMatchIn(fold(direct.query.orEmpty()))) return null
            return Guess(text, direct, !soft || direct == Command.Ask(Missing.DAY_PART) || direct !is Command.PlayMusic && direct !is Command.Ask)
        }
        return timeFirst(text) ?: rules(text, asked)
    }

    /** "daqui a 10 minutos me avisa para...", "tenho médico amanhã às 10, não esquece de me avisar" */
    private fun timeFirst(text: String): Guess? {
        val m = TIME_FIRST.matchEntire(fold(text)) ?: return null
        fun part(i: Int) = m.groups[i]!!.range.let { text.substring(it) }.trim(' ', ',')
        val head = part(1); val tail = part(3)
        val w = WhenParser(head, now).parse()
        if (w.time == null && w.duration == null && w.date == null && w.days.isEmpty() && w.interval == null) return null
        val wake = Regex("me (?:acord|despert)").containsMatchIn(m.groupValues[2])
        val phrase = when {
            w.rest.isBlank() -> "${if (wake) "me acorda" else "me lembra"} $tail $head"
            tail.isEmpty() && !wake -> "me lembra de ${HAVE.replaceFirst(fold(head), "").let { head.takeLast(it.length) }}"
            else -> return null
        }.replace("  ", " ")
        return accept(phrase, true) { it.isReminder || it is Command.SetAlarm || it is Command.Ask }
    }

    private fun rules(text: String, asked: Boolean): Guess? {
        val f = fold(text)
        fun after(regex: Regex) = regex.find(f)?.let { text.substring(it.range.last + 1).trim() }
        after(WARN)?.let { rest -> return accept("me lembra $rest", true) { it.isReminder || it is Command.Ask } }
        after(CALL)?.let { rest ->
            return accept("me lembra $rest", true) { it.isReminder } ?: accept("me acorda $rest", true) { it is Command.SetAlarm }
        }
        after(WAKE_AT)?.let { rest -> return accept("me acorda $rest", true) { it is Command.SetAlarm } }
        after(MUST_WAKE)?.let { rest ->
            return accept("me acorda $rest", false) { it is Command.SetAlarm || it is Command.Ask && "cedo" in fold(rest) }
        }
        after(MUST_REMEMBER)?.let { rest -> return accept("me lembra de $rest", true) { it.isReminder || it is Command.Ask } }
        after(NOTE)?.let { rest -> if (rest.isNotEmpty()) return accept("me lembra de $rest", true) { it.isReminder || it is Command.Ask } }
        after(COUNT)?.let { rest ->
            if (WhenParser(rest, now).parse(timer = true).rest.split(' ').size <= 2) return accept("timer de $rest", true) { it is Command.SetTimer }
        }
        after(ENTER)?.let { rest -> if (rest.isNotEmpty()) return Guess("abre $rest", Command.OpenApp(rest), true) }
        if (SKIP.matches(f)) return accept("próxima", true) { true }
        // "tenho dentista sexta às 15h": não é um pedido, mas vale oferecer
        if (!asked) after(HAVE)?.let { rest ->
            val w = WhenParser(rest, now).parse()
            // "tenho prova amanhã às 8 e tô com medo" é desabafo
            if (w.time != null && !Regex("\\be (?:eu )?(?:es)?t[oa]u?\\b|\\bmas\\b").containsMatchIn(f) && w.rest.split(' ').size in 1..5 && w.rest.isNotBlank()) return accept("me lembra de $rest", false) { it.isReminder }
        }
        return null
    }

    private fun accept(phrase: String, sure: Boolean, wanted: (Command) -> Boolean): Guess? {
        val command = parser.parse(phrase) ?: return null
        // perguntar se é de manhã ou de tarde já é uma confirmação
        if (command == Command.Ask(Missing.DAY_PART)) return Guess(phrase, command, true)
        return if (wanted(command)) Guess(phrase, command, sure) else null
    }

    private val Command.isReminder get() = this is Command.Remind || this is Command.RemindAt || this is Command.RemindEvery

    private companion object {
        val POLITE = Regex(
            "^(?:sera que )?(?:(?:voce |vc )?(?:consegue|pode|poderia)|da|daria|tem como|tem jeito|teria como|(?:e|seria) possivel)(?: (?:de|para|pra|voce|vc))* (?=(?:me )?[a-z]{2,}r\\b)",
        )
        val WISH = Regex("^(?:eu )?(?:queria|gostaria|quero|preciso)(?: muito)? que (?:(?:voce|vc|tu) )?(?:me )?([a-z]+)")
        val VERBS = listOf(
            "abr" to "abre", "toc" to "toca", "toq" to "toca", "coloc" to "coloca", "coloq" to "coloca", "bot" to "coloca", "pus" to "coloca", "ponh" to "coloca",
            "lembr" to "me lembra", "avis" to "me avisa", "acord" to "me acorda", "despert" to "me acorda", "cri" to "cria", "paus" to "pausa",
        )
        val TIME_FIRST = Regex(
            "^(.+?),? (?:e )?(?:(?:voce )?(?:pode |poderia ))?(nao (?:se )?esquec\\w+ de me (?:avisar|lembrar)|me (?:avis|lembr|acord|despert)[ae]r?)\\b(.*)$",
        )
        val INSTRUMENT = Regex("\\b(?:violao|guitarra|piano|teclado|bateria|flauta|baixo|violino|gaita|instrumentos?|sino|campainha|n?iss?o)\\b")
        val HAVE = Regex("^(?:eu )?(?:tenho (?:que |de )?|vou ter (?:que )?|marquei |preciso )(?:um |uma )?")
        val WARN = Regex("^(?:me avis[ae]r?|avis[ae]r? me|me alert[ae]r?|me notifi(?:ca|que|car)|nao (?:se )?esquec\\w+ de me (?:avisar|lembrar))\\b(?! (?:quando|se|assim que)\\b)")
        val CALL = Regex("^me cham[ae]r?\\b(?! de\\b)")
        const val PUT = "(?:coloc[ae]r?|coloque|bot[ae]r?|poe|ponha|program[ae]r?|ajust[ae]r?|ativ[ae]r?|deix[ae]r?)"
        val WAKE_AT = Regex("^$PUT (?:o (?:celular|telefone|despertador|relogio) )?(?:para|pra) (?:me )?(?:despertar|acordar|tocar)\\b")
        val MUST_WAKE = Regex("^(?:eu )?(?:preciso|tenho que|tenho de|vou ter que|vou|quero|devo) (?:me )?(?:acordar|levantar)\\b")
        val MUST_REMEMBER = Regex("^(?:eu )?(?:(?:preciso|tenho que) (?:me )?lembrar|nao (?:posso|quero|devo) (?:me )?esquecer) (?:de (?=[a-z]+r\\b)|que )")
        val NOTE = Regex("^(?:anot[ae]r?|tom[ae] nota)\\b(?: (?:ai|pra mim|para mim))?(?: (?:para|pra) eu)?[ :,-]*")
        val COUNT = Regex("^(?:cont[ae]|marc[ae]|cronometr[ae])(?: ai)? (?=(?:\\S+ )(?:e meia )?(?:minutos?|horas?|segundos?)\\b)")
        val ENTER = Regex("^(?:entr[ae]r?|acess[ae]r?) (?:(?:no|na|em|o|a|ao) )?(?:(?:app|aplicativo) (?:d[aeo] )?)?")
        val SKIP = Regex("passa(?:r)? (?:(?:essa|esta|a|de) )?(?:musica|faixa|proxima)")
    }
}
