package ai.aquila.celular

enum class Kind { CHAT, SEARCH, UNSURE }

/**
 * Classifica a frase que não é um pedido pronto: conversa, pesquisa ou dúvida.
 * Cada sinal soma pontos para um lado. Sem sinal suficiente é dúvida, e a AQUILA pergunta em vez de pesquisar.
 */
object Sorter {
    private class Sign(val points: Int, pattern: String) { val regex = Regex(pattern) }

    private const val QUESTION = "(?:quem|qual|quais|quando|a?onde|quant[oa]s?|por ?que|o que|como|who|what|which|when|where|why|how)"
    // "você sabe quem foi...": a pergunta é o que vem depois
    private val LEAD = Regex(
        "^(?:(?:e|mas|entao|ah|olha|escuta|aquila) )*(?:(?:voce |vc )?(?:sabe|sabia|pode me (?:dizer|falar|explicar)|poderia me (?:dizer|falar|explicar)|consegue me (?:dizer|falar|explicar))(?: me dizer)?|" +
            "(?:do|can|could) you (?:know|tell me)) (?=(?:(?:em|de|para|com|a) )?(?:$QUESTION|se|if)\\b)",
    )

    private val SEARCH = listOf(
        Sign(3, "^(?:(?:e|mas|entao) )?(?:(?:em|de|para|pra|com|a|por|desde|ate) )?(?:$QUESTION|que (?:dia (?:e|foi|era|sera|cai|caiu|vai|d[aeo]|comeca|comecou|termina|tem)|ano|horas?|mes|pais|tipo|idade|animal|cidade|planeta|significa|e))\\b"),
        // no meio da frase só valem as que raramente ligam duas partes de uma história
        Sign(3, "\\S .*\\b(?:qual|quais|preciso de\\b[^?]*\\?)"),
        Sign(6, "\\S .*\\b(?:o que (?:e|sao|causa|usar|visitar|significa|(?:eu )?(?:faco|posso [a-z]+r|[a-z]{2,}r))|quanto (?:custa|posso|devo|tempo)|como (?:se faz|faz|faco|(?:eu )?[a-z]{2,}r))\\b"),
        Sign(3, "^por ?que (?:eu )?(?:sempre |so )?(?:estou|to|sinto|fico|tenho)\\b"),
        Sign(7, "^(?:voce|vc) conhece (?!alguem\\b|algum\\b)"),
        Sign(5, "(?<!\\bel[ea] )(?<!\\bel[ea]s )\\b(?:expli(?:ca|que|car)|significa(?:do|m)?|(?:quero|queria|gostaria de|preciso|quer) (?:saber|aprender(?! a (?:nadar|dirigir|dancar|cantar|tocar|falar|ler|andar|desenhar|pintar|costurar|cozinhar)\\b)|entender|conhecer (?:mais|melhor|sobre|tudo|a historia|a vida))|me ensina|" +
            "(?:fala|fale|conta|conte|diz|diga|falar) (?:mais |tudo |um pouco )?(?:sobre|d[ao]s?|se|$QUESTION)|(?:conta|conte) (?:a|uma) historia d[aeo]s?|explain|tell me about|i want to (?:know|learn))\\b"),
        Sign(4, "\\b(?:noticias?|precos?|cotacao|receitas? (?:de|d[ao]|com|para)|capital d[aeo]|populacao|sinonimos?|beneficios|sintomas|diferencas? entre|definicao|biografia|historia d[aeo]s?|origem d[aeo]|causas? d[aeo]|" +
            "placar|melhores .* d[eo] \\d{4}|news|price of|recipe|symptoms|history of|capital of)\\b"),
        Sign(3, "\\b(?:existem?|pode|podem|posso|devo|faz (?:bem|mal)|e (?:verdade|normal|grave|perigoso|possivel|proibido)|tem como|da (?:para|pra)|is there|are there)\\b.*\\?"),
        Sign(6, "\\b(?:(?:esta|ta) (?:certo|correto)|certo|e verdade)\\s*\\?$"),
        Sign(1, "\\?"),
    )

    private const val I = "eu|mim|comigo|meus?|minhas?|(?:es)?to[u]?|(?:es)?tava|fui|tive|vou|tenho|sou|sinto|acho|adoro|odeio|amo|gosto|queria|quero|preciso|consigo|fiquei|ando|" +
        "comi|dormi|perdi|consegui|sai|cai|bebi|vi|li|ouvi|recebi|esqueci|decidi|nasci|corri|escrevi|vendi|aprendi|descobri|bati|fiz|vim|trouxe|i|i'?m|my|mine"
    private val CHAT = listOf(
        // a pessoa fala de si
        Sign(3, "\\b(?:$I|a gente|nos dois)\\b|^(?:(?:hoje|ontem|ai|ja|nao) )*(?!rei\\b|lei\\b)[a-z]{2,}ei\\b"),
        // ou da AQUILA; "se você beber água do mar" é um você qualquer
        Sign(5, "(?<!\\bse )(?<!^como se )\\b(?:voce|vc|contigo|tua|teu)\\b|\\b(?:quem|como|onde|quando) te\\b|\\b(?:seu|sua|seus|suas) (?:criador\\w*|nome|don[oa]|idade|opiniao|voz|filme|comida|cor|musica|dia|familia|resposta|vida|sonho|time)\\b|" +
            "(?<!how do )(?<!how would )(?<!how can )(?<!if )\\byou\\b|\\byour\\b|^how do you feel\\b"),
        Sign(2, "\\b(?:triste|medo|saudades?|nervos[oa]|ansios[oa]|preguica|feliz|cansad[oa]|chatead[oa]|sozinh[oa]|entediad[oa]|raiva|preocupad[oa]|animad[oa]|me sent\\w+|sad|lonely|bored|tired|happy)\\b"),
        // conselho, consolo, passatempo
        Sign(6, "^(?:e )?(?:agora )?(?:o )?que (?:(?:e que )?eu )?(?:faco|devo fazer|posso fazer)(?: agora| entao| hoje)*\\s*\\??$|\\ba gente (?:pode|podia|vai) fazer\\b|\\bnao sei (?:mais )?o que (?:fazer|faco)\\b|\\bme (?:da|de|daria) (?:um|uma) (?:conselho|palpite|dica)\\s*\\??$|" +
            "\\bme (?:anima|anime|motiva|motive|consola|distrai|surpreend[ae]|elogia)\\b|^(?:voce )?acha que\\b|\\bvale a pena\\s*\\??$|\\bgive me advice\\b|\\bcheer me up\\b"),
        Sign(7, "\\b(?:conta|conte|fala|fale|diz|diga|manda|tell me) (?:ai )?(?:(?:uma?|outr[ao]|alguma?|a|an) (?:historia|curiosidade|coisa|novidade|segredo|story|fun fact)|algo|something)\\b(?! d[aeo]s?\\b| sobre\\b| about\\b)|" +
            "\\b(?:fala|fale|conversa|converse|brinca|talk) (?:comigo|with me|to me)\\b|\\b(?:te contar|adivinha|bater (?:um )?papo|trocar (?:uma )?ideia|trocar ideias|jogar conversa fora)\\b"),
        // gente próxima: "briguei com meu irmão, o que eu faço?" não se resolve pesquisando
        Sign(4, "\\b(?:brig\\w+|discuti|terminei|terminou|me traiu|ciumes|(?:meus?|minhas?) (?:pais|pai|mae|irma|irmao|namorad[oa]|marido|esposa|mulher|chefe|amig[oa]s?|ex))\\b"),
        Sign(7, "^(?:(?:voce|vc) )?(?:pode |poderia |consegue )?me ajud\\w+\\s*\\??$|\\bpreciso de (?:sua |uma )?ajuda$|^(?:(?:me|entao) )*(?:explica|explique|explicar|fala|conta) (?:melhor|mais|direito|isso|isso melhor)\\b\\s*\\??$"),
        // sobre a própria conversa
        Sign(7, "\\bnao (?:foi|era|e) (?:isso|isto|bem isso)\\b|\\b(?:nao entendeu|entendeu errado|voce errou|esta errada|ta errada|(?:ta|esta) (?:me )?(?:ouvindo|escutando)|nao entendi|como assim|nao gostei|gostei)\\b|^repet[ei]\\w*\\b|^(?:voce )?(?:ta|esta) ai\\b"),
        // reações
        Sign(5, "^(?:que (?!dia (?:e|foi|era|sera|cai|caiu|vai|d[aeo]|comeca|comecou|termina|tem)\\b|ano\\b|horas?\\b|mes\\b|pais\\b|tipo\\b|idade\\b|animal\\b|cidade\\b|planeta\\b|significa\\b|e\\b)[^?]*$|(?:ai|nossa|eita|poxa|caramba|droga|affe|credo|uau|puxa|bora|vamos)\\b)"),
        Sign(5, "^(?:k{3,}|(?:ha){2,}|(?:rs){2,}|(?:he){2,})|^(?:muito |bem )?(?:bom|boa|legal|massa)(?: (?:pergunta|ideia|demais|mesmo))?$|^(?:ninguem|todo mundo|tomara|espero que|quem dera)\\b"),
        Sign(8, "^(?:e )?(?:quando|a?onde|quem|qual|como|quanto)\\s*\\??$"),
        Sign(7, "^(?:pode ser|por ?que|serio|talvez|claro|isso(?: mesmo| ai)?|exato|verdade|hoje nao|tanto faz|sei la|nem sei|ta|sim|nao|depende|mais ou menos|e mesmo|eu tambem|com certeza|maybe|really)\\s*\\??$|^(?:sim|nao|serio|claro)[, ]"),
        // uma afirmação, e não uma pergunta
        Sign(3, "^(?!$QUESTION\\b)[^?]*\\b(?:esta|ta|tava|estava|foi|era|sao|ficou|vai|nao|morreu|perdeu|ganhou|nasceu|deu|fugiu|mentiu|brigou|acabou|quebrou|is|was|isn't|didn't)\\b (?!d[aeo]s? )[^?]*$"),
        Sign(3, "^(?:(?:e|mas) )?(?:el[ea]s?|iss[oa]|ess[ea]s?|est[ea]s?|aquel[ea]s?)\\b"),
    )

    private val STARTS_ASKING = Regex("^$QUESTION\\b")
    private val SELF = Regex("\\b(?:$I|me|a gente|voce|vc|te|you|your|seus?|suas?|teu|tua)\\b|^(?!rei\\b|lei\\b)[a-z]{2,}ei\\b")
    private val NOT_TOPIC = Regex(
        "^(?:que|ai|nossa|bora|vamos|e|mas|sim|nao|me|outr[ao]|mais|cancel\\w*|repet\\w*|mud[ae]\\w*|continu\\w*|volt[ae]\\w*|par[ae]|pronto|agora|depois|entao|tipo|assim|isso|aquilo|nada|tudo|algo|alguem|ninguem|sempre|nunca|talvez|muito|so|ate|as|daqui|hoje|amanha|ontem)\\b|" +
            "\\b(?:esta|ta|foi|era|sao|nao|ja|vai|iss[oa]|ess[ea]|ele|ela|aqui|hoje|amanha|as \\d+h?)\\b",
    )

    /** Só um assunto, como "Albert Einstein" ou "benefícios do chá verde". */
    private fun topic(f: String) = '?' !in f && f.split(' ').size <= 6 && !SELF.containsMatchIn(f) && !NOT_TOPIC.containsMatchIn(f)

    /** Tem um sinal de pesquisa. "porque" junto e "por causa", no começo, são uma explicação da pessoa. */
    fun asksFor(f: String) = !f.startsWith("porque ") && !f.startsWith("por causa ") && SEARCH.any { it.points > 1 && it.regex.containsMatchIn(f) }

    /** [chatting]: a frase anterior já era conversa. */
    fun kind(text: String, chatting: Boolean = false): Kind {
        val whole = fold(text).trim().trimEnd('.', '!', ',', ' ').replace(Regex("\\s+"), " ")
        if (whole.none(Char::isLetterOrDigit)) return Kind.UNSURE
        if (Talk.aboutWords(whole)) return Kind.SEARCH
        val f = LEAD.replaceFirst(whole, "")
        // fold() tira o acento, e "Romeu e Julieta" não é "Romeu é..."
        val states = '?' !in f && !STARTS_ASKING.containsMatchIn(f) && Regex("(?:^| )é(?: |$)").containsMatchIn(text.lowercase())
        val search = SEARCH.filter { it.regex.containsMatchIn(f) }.sumOf { it.points } + (if (!states && topic(f)) 3 else 0) +
            // "a Terra é plana?": pergunta que não fala de ninguém da conversa
            (if ('?' in f && !SELF.containsMatchIn(f)) 2 else 0) + (if (f != whole) 3 else 0)
        val chat = CHAT.filter { it.regex.containsMatchIn(f) }.sumOf { it.points } + (if (Talk.isChat(text)) 3 else 0) + (if (states) 3 else 0)
        return when {
            chat >= 3 && chat > search -> Kind.CHAT
            search >= 3 -> Kind.SEARCH
            chatting -> Kind.CHAT
            else -> Kind.UNSURE
        }
    }
}
