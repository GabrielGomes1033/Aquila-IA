package ai.aquila.celular

/** Completa uma pergunta curta com o assunto da anterior: "quem foi Pelé?", "onde ele nasceu?" */
object FollowUp {
    private const val QUESTION = "(?:quem|qual|quais|quando|a?onde|quant[oa]s?|por ?que|o que|como|em que)"
    private val AND = Regex("^(?:e|mas|and) ")
    private val OTHER = Regex("^(d[aeo]s?|n[ao]s?|em|para|pra|o|a|os|as|uma?) (\\S+(?: \\S+){0,3})$")
    private val PRONOUN = Regex("\\b(d|n)?(el[ea]s?)\\b")
    private val OPEN_END = Regex("^$QUESTION\\b.*\\b(?:tem|fica|morreu|nasceu|existe|custa|mede|pesa|serve|funciona|acabou|terminou|comecou|surgiu|vive|viveu)$")
    private val NAME = Regex("\\p{Lu}[\\p{L}\\d.'-]*(?:\\s+(?:(?:d[aeo]s?|e)\\s+)?\\p{Lu}[\\p{L}\\d.'-]*)*")
    private val STARTS = Regex("^(?:$QUESTION|me|pesquis\\w+|fala|conta|explica)$")
    private val WHO = Regex("^(?:quem (?:foi|e|era)|(?:me \\w+ )?(?:o que )(?:e|sao|foi|era)|(?:me )?(?:fala|conta) sobre) (?:(?:um|uma|o|a|os|as) )?")
    private val LINK = Regex(" (?:d[aeo]s?|n[ao]s?|em|para|pra|o|a|os|as|uma?)$", RegexOption.IGNORE_CASE)
    private val LAST_THING = Regex("^.*\\b(?:d[aeo]s?|n[ao]s?|em|o|a|os|as) (?=\\S)")

    /** De quem ou do que a pergunta fala. */
    fun subject(question: String): String? {
        val text = question.trim().trimEnd('?', '.', '!', ' ')
        NAME.findAll(text).map { m ->
            // a frase começa com maiúscula, e isso não é um nome
            if (m.range.first == 0 && STARTS.matches(fold(m.value.substringBefore(' ')))) m.value.substringAfter(' ', "") else m.value
        }.filter { it.isNotEmpty() }.lastOrNull()?.let { return it }
        val f = fold(text)
        val start = (WHO.find(f) ?: LAST_THING.find(f)) ?: return null
        return text.substring(start.range.last + 1).trim().ifEmpty { null }
    }

    /** null quando a frase já se explica sozinha. */
    fun complete(before: String, said: String): String? {
        val end = if (said.trimEnd().endsWith('?')) "?" else ""
        var text = said.trim().trimEnd('?', '.', '!', ' ')
        val linked = AND.find(fold(text))
        if (linked != null) text = text.substring(linked.range.last + 1)
        val f = fold(text)
        val old = before.trim().trimEnd('?', '.', '!', ' ')
        if (linked != null) OTHER.matchEntire(f)?.let { m ->
            if (Regex("\\b(?:$QUESTION|e|foi|esta|ta|nao)\\b").containsMatchIn(m.groupValues[2])) return null
            // "a capital da França" e "da Itália": troca o assunto, com a palavra que o liga à frase
            val subject = subject(before) ?: return null
            val at = old.lastIndexOf(subject)
            val start = old.substring(0, at).trimEnd()
            return (LINK.replace(start, "") + " " + text + old.substring(at + subject.length)).trim() + "?"
        }
        val subject = subject(before) ?: return null
        val asks = Regex("^$QUESTION\\b").containsMatchIn(f) || end.isNotEmpty()
        val pronoun = PRONOUN.find(f)
        if (asks && pronoun != null) {
            val link = when (pronoun.groupValues[1]) { "d" -> "de "; "n" -> "em "; else -> "" }
            return text.replaceRange(pronoun.range, link + subject) + end
        }
        if (OPEN_END.matches(f) && f.split(' ').size <= 4) return "$text $subject$end"
        return null
    }
}
