package ai.aquila.celular

import java.time.Duration
import java.time.LocalDateTime

/** "Já paguei a conta": a pessoa conta que fez o que um lembrete pede. */
class Finished(
    /** Os verbos que a frase pode ser, no infinitivo. Vazio em "já resolvi", que serve para qualquer um. */
    val verbs: Set<String>,
    val name: String,
    /** Disse "já"? Sem ele, só vale com o mesmo verbo do lembrete. */
    val already: Boolean,
) {
    companion object {
        private const val LEAD = "^(?:(?:aquila|pronto|ok|ah|entao|legal|opa)[, ]+)*"
        private val SAID = Regex("$LEAD(?:eu )?(ja )?(?:eu )?([a-z]+)(?: (.+))?$")
        private val PASSIVE = Regex("$LEAD(.+) ja (?:ta|esta|foi|estao|tao|foram) ([a-z]+)$")
        private val JUST = Regex("$LEAD(?:eu )?(?:ja )?acab(?:ei|amos) de ([a-z]*(?:ar|er|ir))(?: (.+))?$")
        private val ENGLISH = Regex("^(?:i|i'?ve|i have) (already )?([a-z]+)(?: (.+))?$")
        private val WHEN = Regex("(?:^|[, ]+)(?:ja|agora|hoje|agora mesmo|agora ha pouco|agora pouco|ha pouco|mais cedo|already|today|just now)$")
        private val IRREGULAR = mapOf("fui" to "ir", "fiz" to "fazer", "vi" to "ver", "dei" to "dar", "trouxe" to "trazer", "pus" to "por", "coloquei" to "colocar", "li" to "ler", "disse" to "dizer", "fomos" to "ir", "fizemos" to "fazer")
        private val PAST = mapOf("took" to "take", "paid" to "pay", "called" to "call", "bought" to "buy", "sent" to "send", "went" to "go", "drank" to "drink", "did" to "do")
        private val ANY = setOf("resolver", "terminar", "acabar", "concluir")
        /** Contar isto não é ter feito: "esqueci o remédio", "marquei o dentista". */
        private val NOT = setOf("marcar", "remarcar", "agendar", "esquecer", "esquecir", "perder", "perdir", "adiar", "querer", "pensar", "gostar", "adorar", "odiar", "mudar", "trocar", "atrasar", "tentar", "falhar", "pular", "ser", "sar", "achar", "procurar")

        /** "paguei" pode ser só "pagar"; "bebi" pode ser "beber" ou "bebir". */
        private fun infinitives(word: String): Set<String> {
            IRREGULAR[word]?.let { return setOf(it) }
            fun first(stem: String) = setOf((if (stem.endsWith("gu") || stem.endsWith("qu")) stem.dropLast(2) + (if (stem.endsWith("gu")) "g" else "c") else stem) + "ar")
            return when {
                word.length > 4 && word.endsWith("amos") -> first(word.dropLast(4))
                word.length > 3 && word.endsWith("ei") -> first(word.dropLast(2))
                word.length > 3 && word.endsWith("i") -> setOf(word.dropLast(1) + "er", word.dropLast(1) + "ir")
                else -> emptySet()
            }
        }

        private fun participle(word: String): Set<String>? = word.trimEnd('s').let { w ->
            when {
                w == "pago" || w == "paga" -> setOf("pagar")
                w == "entregue" -> setOf("entregar")
                w == "feito" || w == "feita" || w == "pronto" || w == "pronta" || w == "resolvido" || w == "resolvida" -> emptySet()
                w.length > 4 && (w.endsWith("ado") || w.endsWith("ada")) -> setOf(w.dropLast(3) + "ar")
                w.length > 4 && (w.endsWith("ido") || w.endsWith("ida")) -> setOf(w.dropLast(3) + "er", w.dropLast(3) + "ir")
                else -> null
            }
        }

        fun read(said: String): Finished? {
            // "já paguei a conta?" é uma dúvida
            if ('?' in said) return null
            var text = Talk.withoutGreeting(said).replace(Regex("\\s+"), " ").trim().trimEnd('.', '!', ',', ' ')
            val late = WHEN.find(fold(text))
            if (late != null) text = text.substring(0, late.range.first)
            val f = fold(text)
            PASSIVE.find(f)?.let { m -> participle(m.groupValues[2])?.let { return Finished(it, m.groupValues[1], true) } }
            ENGLISH.find(f)?.let { m -> PAST[m.groupValues[2]]?.let { return Finished(if (it == "do") emptySet() else setOf(it), m.groupValues[3], m.groupValues[1].isNotEmpty() || late != null) } }
            JUST.find(f)?.let { return Finished(setOf(it.groupValues[1]), it.groupValues[2], true) }
            val m = SAID.find(f) ?: return null
            val verbs = infinitives(m.groupValues[2])
            if (verbs.isEmpty() || verbs.any { it in NOT }) return null
            val any = verbs.any { it in ANY }
            return Finished(if (any) emptySet() else verbs, m.groupValues[3], m.groupValues[1].isNotEmpty() || late != null && late.value.trim(' ', ',') == "ja")
        }

        private fun verb(text: String) = fold(text).substringBefore(' ').takeIf { it in PAST.values || it.length >= 2 && Regex("(?:ar|er|ir|^por)$").containsMatchIn(it) }

        fun find(said: Finished, all: List<Reminder>): List<Reminder> {
            val words = Edits.words(said.name)
            return all.filter { r ->
                val verb = verb(r.text)
                val same = verb != null && verb in said.verbs
                val right = if (said.verbs.isEmpty() || verb == null) said.already else same
                // "já fui" é vago demais; "já bebi", não
                right && if (words.isEmpty()) said.already && same && verb !in setOf("ir", "fazer", "go") else Edits.hasAll(words, r)
            }
        }

        /**
         * Qual das vezes de hoje a pessoa fez: a que está para avisar, ou null quando é a que já avisou.
         * Na dúvida é a que já avisou: pular um remédio por engano é pior que avisar à toa.
         */
        fun turn(same: List<Reminder>, now: LocalDateTime): Reminder? {
            val next = same.minByOrNull { it.at }?.takeIf { it.at.toLocalDate() == now.toLocalDate() && it.at > now } ?: return null
            val last = same.mapNotNull { r ->
                (0L..7L).map { now.toLocalDate().minusDays(it).atTime(r.at.toLocalTime()) }.firstOrNull { it <= now && it.dayOfWeek in r.days }
            }.maxOrNull() ?: return next
            val wait = Duration.between(now, next.at)
            // às 14h30, com avisos às 8h e às 20h, "já tomei" é sobre o das 8h
            if (last.toLocalDate() == now.toLocalDate() && wait > Duration.ofHours(2)) return null
            return next.takeIf { wait < Duration.between(last, now) }
        }
    }
}
