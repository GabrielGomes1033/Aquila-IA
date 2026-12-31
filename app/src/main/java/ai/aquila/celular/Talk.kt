package ai.aquila.celular

/**
 * Reconhece cumprimentos (resposta pronta, na hora) e as formas mais claras de conversa.
 * Quem decide entre conversa e pesquisa é o [Sorter]. Todas as funções recebem o texto como a pessoa disse.
 */
object Talk {
    private const val SEPARATOR = "[\\s,!.?;:-]"
    private fun piece(kind: Courtesy?, pattern: String) = kind to Regex("(?:$pattern)(?=$|$SEPARATOR)")

    private const val HI = "oi+e*|ola|opa|salve|e ai|eai|hey|hi|hello|bom dia|boa tarde|boa noite|good (?:morning|afternoon|evening)|aquila"

    private val PIECES = listOf(
        piece(Courtesy.HELLO, HI),
        piece(
            Courtesy.HOW_ARE_YOU,
            "(?:(?:esta |ta )?(?:tudo|td) (?:bem|bom|certo|tranquilo|joia|beleza|em ordem)|como (?:vai|vao)(?: voce| as coisas)?|" +
                "como (?:e que )?(?:voce )?(?:esta|ta|vai)(?: voce)?|(?:voce )?(?:esta|ta) (?:bem|boa)|how are you(?: doing)?|how(?:'s| is) it going|what'?s up)",
        ),
        piece(
            Courtesy.DAY,
            "como (?:foi|esta|ta|vai|anda|tem sido) (?:o )?(?:seu|teu) (?:dia|fim de semana)|como (?:voce )?(?:passou|dormiu)(?: a noite)?|" +
                "(?:quais (?:sao )?as |alguma )?novidades?|how (?:was|is) your (?:day|weekend)",
        ),
        piece(Courtesy.HOW_ARE_YOU, "e (?:voce|vc|contigo|com voce)"),
        piece(
            Courtesy.THANKS,
            "(?:muito )?(?:obrigad[oa]|brigad[oa]|agradecid[oa]|valeu|thanks|thank you)(?: (?:muito|mesmo|pela (?:ajuda|forca)|por tudo|very much|so much|a lot))?",
        ),
        piece(
            Courtesy.BYE,
            "tchau(?: tchau)?|ate (?:logo|mais|amanha|breve|depois)|bye(?:[ -]bye)?|goodbye|good night|see you(?: later| tomorrow)?|" +
                "durma bem|bom descanso|bom fim de semana|falou|flw|fui",
        ),
        piece(
            Courtesy.OK,
            "ok|okay|beleza|blz|ta (?:bom|certo|ok)|certo|entendi|perfeito|combinado|fechado|show|legal|(?:deixa|deixe) (?:pra|para) la|" +
                "esquece|nada nao|never ?mind|got it|cool|great|al(?:l )?right",
        ),
        piece(
            Courtesy.WHO,
            "quem e (?:voce|vc)|(?:qual )?(?:e )?(?:o )?seu nome|como (?:voce )?se chama|" +
                "voce e (?:um |uma )?(?:robo|human[oa]|pessoa|gente|ia|inteligencia artificial|real|de verdade)|" +
                "who are you|what(?:'?s| is) your name|are you (?:an? )?(?:human|robot|person|ai|real)",
        ),
        piece(Courtesy.JOKE, "(?:me )?(?:conta|conte|contar|fala|diz|diga|manda)(?: ai)?(?: mais)? (?:uma|outra) piada|me (?:faz|faca) rir|tell me (?:a|another) joke|make me laugh"),
        piece(Courtesy.TIRED, "$AM (?:cansad[oa]|exaust[oa]|esgotad[oa]|com sono|tired|exhausted|sleepy)"),
        piece(Courtesy.SAD, "$AM (?:triste|mal|chatead[oa]|desanimad[oa]|(?:pra|para) baixo|ansios[oa]|estressad[oa]|sozinh[oa]|sad|down|anxious|stressed|lonely)"),
        piece(Courtesy.HAPPY, "$AM (?:bem|otim[oa]|feliz|animad[oa]|contente|happy|great|fine|good|excited)"),
        // palavras que acompanham o cumprimento, mas sozinhas não são um
        piece(null, "querid[oa]|amig[oa]|minha (?:linda|querida|amiga|flor)|meu bem|linda|amor|entao|por ai|com voce|contigo|hoje|agora|today|mesmo|tambem|ne|viu|por aqui"),
    )

    private const val AM = "(?:(?:eu )?(?:(?:es)?tou|to|ando|me sinto)|i'?m|i am|i feel)(?: (?:muito|tao|bem|super|meio|um pouco|so|very|really|a bit))?"

    /** Do mais importante para o menos: "oi, obrigada" é um agradecimento. */
    private val PRIORITY = listOf(
        Courtesy.SAD, Courtesy.TIRED, Courtesy.HAPPY, Courtesy.WHO, Courtesy.JOKE, Courtesy.DAY, Courtesy.HOW_ARE_YOU,
        Courtesy.THANKS, Courtesy.BYE, Courtesy.OK, Courtesy.HELLO,
    )

    /** O pedaço mais longo que começa em [from]. */
    private fun next(f: String, from: Int): Pair<Courtesy?, Int>? =
        PIECES.mapNotNull { (kind, regex) -> regex.matchAt(f, from)?.let { kind to it.range.last + 1 } }.maxByOrNull { it.second }

    private fun skip(f: String, from: Int): Int {
        var i = from
        while (i < f.length && (f[i].isWhitespace() || f[i] in ",!.?;:-")) i++
        return i
    }

    /** O tipo de cumprimento quando a frase inteira é só isso; "bom dia Vietnã" não é. */
    fun courtesy(text: String): Courtesy? {
        val f = fold(text)
        val found = mutableSetOf<Courtesy>()
        var i = skip(f, 0)
        while (i < f.length) {
            val (kind, end) = next(f, i) ?: return null
            kind?.let(found::add)
            i = skip(f, end)
        }
        return PRIORITY.firstOrNull { it in found }
    }

    private val LEADING = setOf(Courtesy.HELLO, Courtesy.HOW_ARE_YOU, Courtesy.DAY, Courtesy.THANKS, Courtesy.OK)

    // sem pontuação (voz), só dá para tirar o cumprimento se o que sobra começa como um pedido
    private val REQUEST = Regex(
        "(?:quem|qual|quais|quando|onde|quanto|quantos|como|por ?que|o que|que |me |abre|abra|toca|toque|pesquis|procur|vai |sera|preciso|quero|" +
            "who|what|when|where|how|why|open|play|search|remind|set |will |can )",
    )

    /** "bom dia, quem inventou o telefone?" devolve "quem inventou o telefone?". */
    fun withoutGreeting(text: String): String {
        val f = fold(text)
        var i = skip(f, 0)
        var cut = 0
        var greeted = false
        while (i < f.length) {
            val (kind, end) = next(f, i) ?: break
            if (kind != null && kind !in LEADING) break
            greeted = greeted || kind != null
            val after = skip(f, end)
            val punctuated = f.substring(end, after).any { it in ",!.?;:" }
            if (greeted && after < f.length && (punctuated || REQUEST.matchesAt(f, after))) cut = after
            i = after
        }
        return text.substring(cut)
    }

    // fala de si, dela ou só reage: não há o que pesquisar
    private val ABOUT_HER = Regex(
        "\\b(?:voce (?:gosta|curte|sente|dorme|sonha|tem (?:sentimentos|medo|namorad[oa]|amig[oa]s|familia)|esta feliz|e feliz)|" +
            "(?:o )?que (?:voce )?(?:esta|ta) fazendo|(?:o )?que voce (?:faz|fez) hoje|gosto (?:muito )?de voce|te (?:amo|adoro)|" +
            "senti (?:a )?(?:sua |tua )?(?:falta|saudades?)|saudades? (?:de voce|sua)|" +
            "voce e (?:muito |tao |bem |super )?(?:linda|legal|incrivel|inteligente|chata|fofa|engracada|burra|otima|demais|maravilhosa)|" +
            "(?:sua|tua) (?:cor|comida|musica|banda|serie) (?:favorita|preferida)|(?:seu|teu) (?:filme|time|animal|livro) (?:favorito|preferido)|" +
            "do you (?:like|love|sleep|dream|feel)|i (?:love|like|miss) you)\\b",
    )
    private val REACTION = Regex(
        "(?:(?:k{3,}|(?:ha){2,}h?|(?:rs){1,}|(?:he){2,})[\\s!.]*)+|" +
            "(?:que (?:legal|bom|massa|otimo|pena|chato|triste|lindo|fofo)|nossa|caramba|poxa|serio|verdade|pois e|faz sentido|imagina)(?: (?:mesmo|hein|ne|demais|aquila))?[\\s!.?]*",
    )
    private val PERSONAL = Regex(
        "^(?:(?:ai|ah|entao|hoje|ontem|cara|nossa|poxa|sabe) )*(?:(?:eu )?(?:estou|to|tou|tava|estava|fiquei|acordei|tive|passei|fui|vou|amo|adoro|odeio|gosto|acho|ando|consegui|" +
            "terminei|comecei|sai|cheguei|briguei|sinto|me sinto)\\b|(?:o )?meu (?:dia|fim de semana|trabalho|chefe)\\b|i'?m\\b|i (?:am|feel|had|love|hate|went|got)\\b)|" +
            "^hoje (?:o dia )?(?:foi|esta|ta)\\b|\\b(?:quero|preciso|queria|vamos|podemos) (?:conversar|desabafar|bater (?:um )?papo)\\b|\\bconversa(?:r)? comigo\\b",
    )
    /** Sinais de que a pessoa quer uma informação, mesmo falando de si. */
    private val ASKS = Regex(
        "\\b(?:quem|quando|onde|quanto|quantos|quantas|qual|quais|o que|como|por ?que|sera|sabe (?:se|me)|explica|explique|significa|pesquis\\w*|procur\\w*|" +
            "busc\\w*|noticias?|preco|receita|diz|diga|dizer|fala sobre|falar sobre|conta sobre|ensina\\w*|me ajuda|devo|posso|" +
            "e (?:normal|grave|perigoso|verdade que)|preciso (?:de|ter)\\b[^?]*\\?|who|when|where|how|what|why|search)(?:\\b|(?<=\\?))",
    )
    /** Perguntas sobre uma frase, e não sobre quem fala: "o que significa I love you?" */
    private val ABOUT_WORDS = Regex(
        "\\b(?:significa(?:do)?|traduz\\w*|traducao|como (?:e que )?(?:se |eu |a gente )?(?:diz|digo|fala|falo|escreve|escrevo|dizer|falar|escrever)|(?:quem|qual banda) (?:canta|cantou|escreveu|compos|disse)|letra d[eao]|" +
            "translate|what does|how (?:do|would) (?:you|i) say|who (?:sings|sang|wrote|said)|lyrics)\\b",
    )

    fun aboutWords(folded: String) = ABOUT_WORDS.containsMatchIn(folded)

    /** Conversa que não é um cumprimento pronto: a resposta vem sem pesquisa. */
    fun isChat(text: String): Boolean {
        val f = fold(text).trim()
        if (ABOUT_WORDS.containsMatchIn(f)) return false
        if (ABOUT_HER.containsMatchIn(f) || REACTION.matches(f)) return true
        // "sabe, hoje foi difícil" é desabafo; "como fazer" é pergunta
        return PERSONAL.containsMatchIn(f) && !ASKS.containsMatchIn(f)
    }
}
