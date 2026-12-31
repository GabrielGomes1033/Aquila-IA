package ai.aquila.celular

import kotlin.random.Random

/** Respostas de conversa para quando não há uma IA disponível. Nenhuma inventa fatos sobre a pessoa. */
object SmallTalk {
    /** Com [always], a resposta pronta vale mesmo com uma IA: ela erraria a própria idade ou quem a fez. */
    private class Subject(pattern: String, val pt: List<String>, val en: List<String>, val always: Boolean = false, val again: Boolean = false) { val regex = Regex(pattern) }

    private val SUBJECTS = listOf(
        Subject("\\b(?:quem (?:e (?:o |a )?)?(?:te|seu|sua|voce) ?(?:criou|criador\\w*|fez|inventou|programou|don[oa])|quem (?:criou|fez|inventou) voce|who (?:made|created|built) you)\\b",
            listOf("Fui criada pela Aquila Technology, para ajudar no dia a dia pelo celular."), listOf("I was created by Aquila Technology, to help with everyday things on your phone."), always = true),
        Subject("\\b(?:quantos anos (?:voce|vc) tem|(?:qual )?(?:e )?(?:a )?sua idade|how old are you)\\b",
            listOf("Não tenho idade como as pessoas. Sou um programa, e nasci há pouco tempo."), listOf("I don't have an age like people do. I'm a program, and a fairly new one."), always = true),
        Subject("\\bonde (?:voce|vc) (?:mora|vive|fica|esta)\\b|\\bwhere (?:do|are) you\\b",
            listOf("Eu moro aqui, no seu celular."), listOf("I live right here, in your phone."), always = true),
        Subject("\\b(?:(?:ta|esta) (?:me )?(?:ouvindo|escutando)|(?:ta|esta) ai|me ouve|can you hear me|are you there)\\b",
            listOf("Estou aqui, pode falar.", "Sim, pode falar."), listOf("I'm here, go ahead.", "Yes, go ahead."), always = true),
        Subject("\\b(?:nao (?:foi|era|e) (?:isso|isto|bem isso)|nao entendeu|entendeu errado|voce errou|(?:ta|esta) errada|entendeu o que eu|not what i|you misunderstood)\\b",
            listOf("Desculpa, entendi errado. Pode dizer de outro jeito?", "Foi mal, me confundi. Me diz de novo com outras palavras?"),
            listOf("Sorry, I got that wrong. Could you say it another way?"), always = true),
        Subject("^(?:(?:voce|vc) )?(?:pode |poderia |consegue )?me ajud\\w+\\s*\\??$|\\bpreciso de (?:sua |uma )?ajuda$",
            listOf("Claro! Me diz do que você precisa.", "Posso sim. O que você precisa?"), listOf("Of course! What do you need?"), always = true),
        Subject("^(?:voce|vc) (?:sabe|fala|entende) (?:ingles|portugues|outr\\w+ (?:lingua|idioma)s?)\\s*\\??$",
            listOf("Entendo pedidos em português e em inglês."), listOf("I understand Portuguese and English."), always = true),
        Subject("^repet[ei]\\w*\\b", listOf("O que eu disse continua na tela. Se quiser, faça o pedido de novo."), listOf("What I said is still on the screen."), always = true),
        Subject("^(?:e )?(?:quando|a?onde|quem|qual|como|quanto)\\s*\\??$", listOf("Pode fazer a pergunta completa? Assim eu acerto melhor."), listOf("Could you ask the full question?")),
        Subject("^(?:como assim|nao entendi|por ?que)\\s*\\??$|^(?:(?:me|entao) )*(?:explica|explique|explicar|fala|conta) (?:melhor|mais|direito|isso)\\b",
            listOf("Acho que não fui clara. Que parte você quer que eu explique?", "Me diz qual parte ficou confusa, que eu tento de outro jeito."), listOf("Maybe I wasn't clear. Which part should I explain?")),
        Subject("\\b(?:burra|chata|idiota|inutil|ridicula|horrivel voce|nao sabe|nao gostei|te odeio|stupid|useless)\\b",
            listOf("Desculpa por não ajudar como você queria. Me diz o que faltou?", "Entendo a irritação. O que eu posso fazer melhor?", "Ainda estou aprendendo. Tenta me pedir de outro jeito?"),
            listOf("Sorry I didn't help the way you wanted. What was missing?")),
        Subject("\\b(?:morreu|faleceu|luto|perdi (?:meu|minha)|died|passed away)\\b",
            listOf("Sinto muito mesmo pela sua perda. Quer me contar um pouco sobre quem se foi?", "Que notícia difícil, sinto muito. Não precisa ter pressa: estou aqui se quiser falar."),
            listOf("I'm so sorry for your loss. Would you like to tell me about them?")),
        Subject("\\bgravid[ao]\\b|\\bpregnant\\b", listOf("Que novidade importante! Como você está se sentindo?"), listOf("That's big news! How are you feeling?")),
        Subject("\\b(?:febre|gripad[oa]|enjo\\w+|tontura|dor(?:es)? (?:de|no|na)|doi|doendo|(?:de|no) (?:um )?medico|passei mal|fever|headache|hurts)\\b",
            listOf("Espero que melhore logo. Se piorar ou não passar, procure um médico. Se quiser, crio um lembrete para remédio ou consulta.", "Cuida de você: descansa e bebe água. Se for forte ou demorar a passar, vale procurar atendimento."),
            listOf("I hope you feel better soon. If it gets worse or doesn't pass, see a doctor.")),
        Subject("\\b(?:doente|internad[oa]|hospital|cirurgia|passando mal|sick|surgery)\\b",
            listOf("Que preocupação, sinto muito. Se for ajudar, posso lembrar de remédios e consultas.", "Espero que melhore logo. Como estão as coisas agora?"),
            listOf("That's worrying, I'm sorry. I can remind you of medicine and appointments if it helps.")),
        Subject("\\b(?:brig(?:ou|uei|amos|ando|a|am)|discuti\\w*|termin(?:ou|ei|amos)|me traiu|mentiu|nao me (?:ouve|escuta|entende)|broke up|argued|fight)\\b",
            listOf("Isso magoa mesmo. O que aconteceu?", "Sinto muito. Às vezes ajuda deixar a poeira baixar antes de conversar. Como você está se sentindo?", "Deve ter sido chato. Quer me contar como começou?"),
            listOf("That hurts. What happened?", "I'm sorry. How are you feeling about it?")),
        Subject("\\b(?:demitid[oa]|desempregad[oa]|perdi o emprego|mandad[oa] embora|got fired|lost my job)\\b",
            listOf("Sinto muito, essa notícia pesa. Hoje talvez seja dia só de respirar. Quer falar sobre isso?"), listOf("I'm sorry, that's heavy news. Do you want to talk about it?")),
        Subject("^(?!.*\\b(?:nao|esqueci|perdi|sem)\\b).*\\b(?:promocao|passei n[ao]|tirei (?:dez|nota|10)|ganhei|consegui|aniversario|nasceu|ferias|comprei|deu certo|got the job|birthday|i won)\\b",
            listOf("Que notícia boa! Parabéns! Como você vai comemorar?", "Olha só, que alegria! Me conta mais.", "Parabéns! Você merece aproveitar esse momento."), listOf("That's great news! Congratulations! How will you celebrate?")),
        Subject("\\b(?:nervos[oa]|ansios[oa]|medo|preocupad[oa]|prova|entrevista|apresentacao|nervous|anxious|afraid|worried)\\b",
            listOf("É normal ficar assim antes de algo importante. Respira fundo. O que mais te preocupa?", "Um passo de cada vez. Se ajudar, me conta qual é a parte mais difícil.", "Dá um frio na barriga mesmo. O que te deixaria com mais segurança?"),
            listOf("It's normal to feel that way before something important. What worries you most?")),
        Subject("\\b(?:saudades?|falta d[aeo]|sinto falta|miss)\\b",
            listOf("Saudade aperta mesmo. Que lembrança veio à cabeça?", "Dá para sentir o carinho nisso. Que tal mandar uma mensagem ou olhar umas fotos?"), listOf("Missing someone is hard. What memory came to mind?")),
        Subject("^(?!.*\\b(?:voce|vc)\\b).*\\b(?:sozinh[oa]|ninguem (?:gosta|liga|me)|triste|vida (?:ta|esta) (?:dificil|ruim)|nao consigo dormir|sem dormir|difici?l|lonely|hard)\\b",
            listOf("Sinto que o momento está pesado. Falar com alguém de confiança ajuda, e aqui você também pode desabafar. O que mais está pesando?", "Obrigada por me contar. Quer dizer o que aconteceu?"),
            listOf("That sounds heavy. Talking to someone you trust helps, and you can vent here too. What's weighing on you?")),
        Subject("\\b(?:conselho|palpite|que (?:eu )?(?:faco|devo fazer|posso fazer|voce faria)|nao sei (?:mais )?o que (?:fazer|faco)|acha que|vale a pena|sera que|devo|advice|should i)\\b",
            listOf("Uma ideia que costuma ajudar: escreva os prós e os contras e durma sobre o assunto antes de decidir. O que pesa mais para você?", "Pensa assim: daqui a um ano, qual escolha você gostaria de ter feito?", "Eu começaria pelo passo menor, aquele que dá para fazer hoje. Qual seria?"),
            listOf("Try listing the pros and cons and sleeping on it. What matters most to you?", "A year from now, which choice would you be glad you made?"), again = true),
        Subject("\\b(?:me (?:anima|anime|motiva|motive|consola|elogia)|cheer me up|motivate me)\\b",
            listOf("Você já passou por dias difíceis e chegou até aqui. Hoje, basta o próximo passo.", "Não precisa fazer tudo de uma vez: escolha uma coisa pequena e comece por ela.", "Feito com calma também é feito. Vai no seu ritmo."),
            listOf("You've been through hard days and made it here. Today, just take the next step."), again = true),
        Subject("\\b(?:curiosidade|algo interessante|alguma coisa interessante|fun fact|something interesting)\\b",
            listOf("O polvo tem três corações.", "Em Vênus, um dia dura mais que um ano.", "A luz do Sol leva cerca de oito minutos para chegar até aqui.", "Para a botânica, a banana é uma baga, e o morango não é.", "O Brasil só não faz fronteira com dois países da América do Sul: Chile e Equador."),
            listOf("An octopus has three hearts.", "On Venus, a day lasts longer than a year.", "Sunlight takes about eight minutes to reach us."), again = true),
        Subject("\\b(?:historia|story)\\b",
            listOf("Um farol achava que não servia para nada, porque nunca saía do lugar. Numa noite de tempestade, dez barcos voltaram para casa por causa dele. Desde então, ele brilha sem reclamar.",
                "Uma menina plantou uma semente e reclamava todo dia que nada acontecia. A avó disse: ela está ocupada fazendo raiz. Na primavera, veio a flor.",
                "Um relógio atrasava cinco minutos, e todos queriam trocá-lo. Só o dono não deixou: era o tempo que ele usava para tomar café com calma."),
            listOf("A lighthouse thought it was useless because it never went anywhere. One stormy night, ten boats got home because of it. It has shone without complaint ever since."), again = true),
        Subject("\\b(?:conta|fala|diz|manda)\\b.*\\bengracad[oa]\\b|\\bme faz rir\\b|\\bfunny\\b", Lines.JOKES_PT, Lines.JOKES_EN, again = true),
        Subject("\\b(?:entediad[oa]|tedio|sem nada (?:pra|para) fazer|a gente pode fazer|bored)\\b",
            listOf("Que tal uma música, uma curiosidade ou uma piada? É só pedir.", "Dá para aproveitar e fazer algo pequeno que você vem adiando. Ou me pede uma história."), listOf("How about some music, a fun fact or a joke? Just ask.")),
        Subject("\\b(?:preguica|cansad[oa]|corrido|puxado|exaust[oa]|tired)\\b",
            listOf("Dia puxado, hein? Uma pausa curta já ajuda.", "Se puder, descansa um pouco. O resto espera."), listOf("Long day? Even a short break helps.")),
        Subject("\\b(?:o que (?:voce|vc) acha de mim|what do you think of me)\\b",
            listOf("Ainda conheço pouco de você, mas gosto quando você aparece para conversar."), listOf("I still know little about you, but I like it when you drop by to talk.")),
        Subject("\\b(?:sabe cantar|canta (?:pra|para) mim|can you sing)\\b",
            listOf("Cantar eu ainda não sei, mas posso tocar uma música. Diga, por exemplo, \"toca Djavan\"."), listOf("I can't sing yet, but I can play a song. Say, for example, \"play Coldplay\".")),
        Subject("\\b(?:deus|religiao|politica|em quem (?:voce )?vota|god)\\b",
            listOf("Prefiro não tomar partido nesse assunto. E para você, o que faz sentido?"), listOf("I'd rather not take sides on that. What makes sense to you?")),
        Subject("\\b(?:voce|vc) (?:acha|prefere|gosta|curte|acredita|tem (?!certeza))|\\b(?:sua opiniao|(?:seu|sua) \\w+ (?:favorit|preferid)[oa])\\b|\\bque (?:voce|vc) acha\\b|\\bdo you (?:like|prefer|think)\\b|\\bfavorite\\b",
            listOf("Sou uma inteligência artificial, então não tenho gosto próprio. Mas quero saber o seu: o que você acha?", "Não vivo isso como uma pessoa, mas fico curiosa. E você, o que pensa?"),
            listOf("I'm an artificial intelligence, so I don't have tastes of my own. What about you?")),
        Subject("\\b(?:fala|me fala) (?:um pouco )?de (?:voce|si)\\b|\\babout yourself\\b",
            listOf("Sou a AQUILA, uma inteligência artificial que mora no seu celular. Cuido de lembretes, alarmes e músicas, respondo perguntas e também converso."), listOf("I'm AQUILA, an artificial intelligence in your phone. I handle reminders, alarms and music, answer questions, and chat too."), always = true),
        Subject("\\b(?:melhor amiga|te (?:amo|adoro)|gosto de voce|gostei|(?:voce e|voz) (?:\\w+ )?(?:linda|legal|incrivel|inteligente|fofa|otima|engracada|demais|maravilhosa)|love you)\\b",
            listOf("Que carinho! Obrigada, gosto de conversar com você.", "Ganhei o dia. Obrigada!"), listOf("That's so kind, thank you!")),
        Subject("\\b(?:fala|converse|conversa) comigo\\b|\\b(?:conversar|bater (?:um )?papo|trocar (?:uma )?ideia|desabafar|te contar|segredo|let'?s talk|talk to me)\\b",
            listOf("Vamos! Como está sendo o seu dia?", "Claro, sou toda ouvidos. Por onde quer começar?", "Pode falar, estou te ouvindo."), listOf("Sure! How is your day going?", "Of course, I'm all ears.")),
        Subject("\\badivinha\\b", listOf("Agora fiquei curiosa! O que aconteceu?"), listOf("Now I'm curious! What happened?")),
        Subject("\\b(?:problema|trabalho|chefe|emprego|salario|estudo|faculdade|escola|work|boss|job)\\b",
            listOf("Entendi. O que mais te incomoda nisso?", "Isso toma energia mesmo. O que você gostaria que mudasse?", "Me conta melhor: o que aconteceu?"), listOf("I see. What bothers you most about it?")),
        Subject("^(?:sim|claro|pode ser|isso|exato|com certeza|verdade|yes|sure)\\b", listOf("Entendi. E o que mais?", "Certo. Me conta mais."), listOf("Got it. What else?")),
        Subject("^(?:nao|hoje nao|nao,? hoje nao|nao,? obrigad[oa]|no)$", listOf("Tudo bem. Se mudar de ideia, é só falar.", "Sem problema."), listOf("That's fine. Just let me know.")),
        Subject("^(?:(?:k{3,}|(?:ha){2,}h?|(?:rs)+)[\\s!.]*)+$", listOf("Adoro quando você ri!", "Essa risada me animou."), listOf("I love it when you laugh!")),
        Subject("^(?:que (?:legal|bom|massa|otimo|lindo|dia lindo)|muito bom|.*\\bfoi (?:muito )?(?:bom|boa|otim[oa]|legal))\\b", listOf("Que bom! O que você mais gostou?", "Fico feliz. Me conta mais."), listOf("Nice! What did you like most?")),
        Subject("^(?:que (?:saco|chato|pena|triste|droga)|droga|affe|poxa)\\b", listOf("Que chato. O que houve?", "Poxa. Quer desabafar?"), listOf("That's annoying. What happened?")),
    )

    private val LISTEN_PT = listOf(
        "Entendi. Me conta mais.", "Estou te ouvindo, pode continuar.", "Certo. Quer me contar mais sobre isso?", "Entendi. E o que mais?",
        "Pode continuar. Se quiser que eu procure algo, comece com \"pesquisa\".",
    )
    private val LISTEN_EN = listOf("I see. Tell me more.", "I'm listening, go on.", "Go on. If you want me to look something up, start with \"search\".")
    // perguntas feitas a ela que não têm resposta pronta
    private val ASKED_PT = listOf(
        "Essa eu não sei responder. E você, o que acha?", "Não sei dizer. Se for para eu procurar, comece com \"pesquisa\".", "Boa pergunta, mas essa eu fico devendo.",
    )
    private val ASKED_EN = listOf("I don't know that one. What do you think?", "I can't say. If you want me to look it up, start with \"search\".")

    private var before = ""

    private fun find(text: String): Subject? { val f = fold(text).trim().trimEnd('.', '!', ' '); return SUBJECTS.firstOrNull { it.regex.containsMatchIn(f) } }

    /** Nunca a mesma frase duas vezes seguidas. */
    @Synchronized private fun pick(from: List<String>, random: Random): String =
        (from.filter { it != before }.ifEmpty { from }).random(random).also { before = it }

    fun reply(text: String, lang: Lang, random: Random = Random.Default): String =
        pick(find(text)?.let { if (lang == Lang.PT) it.pt else it.en } ?: when {
            '?' in text -> if (lang == Lang.PT) ASKED_PT else ASKED_EN
            else -> if (lang == Lang.PT) LISTEN_PT else LISTEN_EN
        }, random)

    /** A resposta pronta que vale mesmo com uma IA, ou null. */
    fun fixed(text: String, lang: Lang): String? = find(text)?.takeIf { it.always }?.let { reply(text, lang) }

    /** "outra": faz sentido pedir de novo? */
    fun canRepeat(text: String) = find(text)?.again == true
}
