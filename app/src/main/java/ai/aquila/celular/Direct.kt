package ai.aquila.celular

/**
 * Sem o modelo de IA ninguém lê o trecho achado. Aqui se procura um sinal de que ele responde: o assunto certo e o tipo de
 * dado pedido (um número com a coisa contada, uma data, uma causa, o mesmo superlativo). Sem sinal, a AQUILA diz que não achou.
 * Nunca escolhe uma frase do artigo: isso erra com confiança. Só em português.
 */
object Direct {
    private val WEAK = ("quem quando onde aonde como porque quanto quantos quanta quantas fica ficam esta estao tem ha existe existem pode ser " +
        "mais muito ano dia data numero motivo razao nome funciona funcionam").split(" ").toSet()
    private val WHY = Regex("^(?:por ?que|pra que|para que|qual (?:e )?(?:o motivo|a razao|a causa))\\b")
    private val CAUSE = Regex("\\b(?:porque|devido a|por causa|causad[oa]s?|em razao d|em virtude d|resulta(?:do)? d|gracas a|provocad[oa]s?)")
    private val RECIPE = Regex("^como (?:se )?(?:faz|fazer|faco|fazem|usar|uso|instalar|instalo|consertar|conserto|limpar|limpo|tirar|tiro|cozinhar|preparar)\\b")
    private val COUNT = Regex("^quant[oa]s (\\p{L}{3,})")
    private val MEASURE = Regex("^(?:quanto (pesa|mede|custa|dura|vive|tempo|vale)|qual (?:e )?[ao] (distancia|velocidade|peso|altura|tamanho|temperatura|duracao|profundidade|largura|comprimento|idade|area|populacao|preco|valor))\\b")
    private val WHEN = Regex("^(?:quando|(?:em )?que (?:ano|dia|data|seculo|mes))\\b")
    private val TOP = Regex("\\b(?:(maior|menor|melhor|pior|primeir[oa]|ultim[oa])(?:es|s)? (\\p{L}{3,})|(\\p{L}{3,}) mais (\\p{L}{3,}))")
    private val MADE = Regex("^quem (invent|descob|fund|cri|comp|ganh|venc|constr)")
    private const val NUMBER = "(?:\\d[\\d.,\u00a0]*|dois|duas|tres|quatro|cinco|seis|sete|oito|nove|dez|onze|doze|vinte|trinta|cem|mil)"
    private val UNITS = mapOf(
        "pesa" to "(?:kg|quilos?|quilogramas?|toneladas?|gramas?|g|t)", "peso" to "(?:kg|quilos?|quilogramas?|toneladas?|gramas?|g|t)",
        "custa" to "(?:reais|dolares|euros)", "preco" to "(?:reais|dolares|euros)", "vale" to "(?:reais|dolares|euros)", "valor" to "(?:reais|dolares|euros)",
        "dura" to TIME, "vive" to TIME, "tempo" to TIME, "duracao" to TIME, "idade" to TIME,
        "velocidade" to "(?:km/h|m/s|quilometros por|metros por|nos)", "temperatura" to "(?:°|graus|k\\b)",
        "area" to "(?:km|quilometros|hectares|m2|m²|metros)", "populacao" to "(?:milhoes|mil|habitantes|pessoas|bilhoes)",
    )
    private const val TIME = "(?:anos?|meses|semanas?|dias?|horas?|minutos?|segundos?|milhoes|bilhoes)"
    private const val LENGTH = "(?:km|quilometros?|metros?|m|cm|centimetros?|milimetros?|mm|mil|milhoes)"

    private fun words(text: String) = fold(text).split(Regex("[^\\p{L}\\p{N}]+")).filter { it.length > 2 || it.isNotEmpty() && it.all(Char::isDigit) }
    // o começo da palavra basta: "inventou" e "inventor"
    private fun has(text: String, word: String) = Regex("(?<![\\p{L}\\p{N}])" + Regex.escape(word.take(5))).containsMatchIn(text)
    private fun terms(question: String) = Answers.keywords(question).split(' ').flatMap(::words).filter { it !in WEAK }
    private fun name(document: Document) = fold(document.source.title.removePrefix("Wikipédia: ")).replace(Regex("\\s*\\([^)]*\\)"), "")

    /** O artigo é sobre o assunto: o título está todo na pergunta, ou a pergunta toda no título. */
    fun near(question: String, document: Document): Boolean {
        val title = name(document)
        val asked = terms(question)
        val own = words(title).filter { it !in setOf("dos", "das") }
        if (asked.isEmpty() || own.isEmpty()) return false
        val text = asked.joinToString(" ")
        return own.all { has(text, it) } || asked.all { has(title, it) }
    }

    /** Se [excerpt], o trecho que vai aparecer, traz sinal de resposta. */
    fun answers(question: String, document: Document, excerpt: String): Boolean {
        val f = fold(question).trim().replace(Regex("^(?:(?:e|mas|aquila|me (?:diz|diga|fala|explica)|(?:voce |vc )?sabe(?: me dizer)?) )+"), "")
        val title = name(document)
        // uma lista quase nunca traz a resposta no começo
        if (title.startsWith("lista d") && !Regex("\\b(?:lista|quais)\\b").containsMatchIn(f)) return false
        val text = fold(excerpt)
        val asked = terms(question)
        val near = near(question, document)
        val covered = asked.all { has("$title $text", it) }
        if (WHY.containsMatchIn(f)) return near && CAUSE.containsMatchIn(text)
        if (RECIPE.containsMatchIn(f)) return false
        COUNT.find(f)?.let { m -> return (near || covered) && Regex("\\b$NUMBER (?:\\S+ ){0,2}${Regex.escape(m.groupValues[1].take(5))}").containsMatchIn(text) }
        TOP.find(f)?.let { m ->
            val (top, thing, before, quality) = m.destructured
            val same = if (top.isNotEmpty()) "${Regex.escape(top.trimEnd('o', 'a'))}\\w* (?:\\S+ )?${Regex.escape(thing.take(5))}"
                else "(?:${Regex.escape(before.take(5))}\\w* mais ${Regex.escape(quality.take(5))}|mais ${Regex.escape(quality.take(5))}\\w* ${Regex.escape(before.take(5))})"
            // na mesma frase precisa estar também o lugar: "do Japão", "do mundo"
            val place = Regex("\\b(?:d[aeo]s?|n[ao]s?|em) (\\p{L}{3,})\\W*$").find(f)?.groupValues?.get(1)
            return text.split(Regex("(?<=\\p{L}{3})[.;] ")).any { Regex("\\b$same").containsMatchIn(it) && (place == null || has(it, place)) }
        }
        MEASURE.find(f)?.let { m ->
            val unit = UNITS[m.groupValues[1].ifEmpty { m.groupValues[2] }] ?: LENGTH
            return near && Regex("(?:r\\$|us\\$)\\s?\\d|\\b$NUMBER(?: a $NUMBER)?\\s?(?:mil |milhoes de |bilhoes de )?$unit(?![\\p{L}])").containsMatchIn(text) || covered && asked.size > 1 && Regex("\\d").containsMatchIn(text)
        }
        if (WHEN.containsMatchIn(f)) return near && Regex("\\b\\d{3,4}\\b").containsMatchIn(text)
        // o artigo do rádio sem dizer quem inventou não responde "quem inventou o rádio?"
        MADE.find(f)?.let { m -> return (if (m.groupValues[1] in setOf("invent", "descob")) near else near || covered) && Regex("\\b${m.groupValues[1]}").containsMatchIn(text) }
        if (f.startsWith("quem ") && !Regex("^quem (?:e|foi|era|sao|foram)\\b").containsMatchIn(f)) return near || covered
        return covered
    }
}
