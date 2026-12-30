package ai.aquila.celular

import org.json.JSONException
import org.json.JSONObject
import kotlin.random.Random

enum class Tone { CASUAL, NEUTRAL, FORMAL }
enum class Length { SHORT, NORMAL, LONG }
enum class Depth { SIMPLE, NORMAL, TECHNICAL }
enum class Pace { CALM, NORMAL, FAST }

/** O jeito de conversar que cada pessoa escolheu. Muda a forma, nunca os fatos. [name] é null se ela não quer ser chamada pelo nome. */
data class Style(
    val tone: Tone = Tone.NEUTRAL,
    val length: Length = Length.NORMAL,
    val depth: Depth = Depth.NORMAL,
    val pace: Pace = Pace.NORMAL,
    val emoji: Boolean = false,
    val humor: Boolean = false,
    val name: String? = null,
) {
    /** Orientação para o modelo de IA. O nome não entra: ele não precisa sair daqui. */
    val instructions: String
        get() = listOfNotNull(
            when (tone) {
                Tone.CASUAL -> "Fale de um jeito informal e próximo, como numa conversa entre amigos, sem palavrões."
                Tone.FORMAL -> "Use linguagem formal e cortês, sem gírias."
                Tone.NEUTRAL -> null
            },
            when (depth) {
                Depth.SIMPLE -> "Explique com palavras simples e, se ajudar, um exemplo do dia a dia."
                Depth.TECHNICAL -> "Use os termos técnicos corretos."
                Depth.NORMAL -> null
            },
            if (humor) "Pode usar humor leve, menos em assuntos sérios." else null,
        ).joinToString(" ")

    fun json() = JSONObject().put("tone", tone).put("length", length).put("depth", depth).put("pace", pace)
        .put("emoji", emoji).put("humor", humor).put("name", name).toString()

    companion object {
        fun parse(text: String): Style? = try {
            JSONObject(text).run {
                Style(
                    Tone.valueOf(getString("tone")), Length.valueOf(getString("length")), Depth.valueOf(getString("depth")), Pace.valueOf(getString("pace")),
                    getBoolean("emoji"), getBoolean("humor"), optString("name").ifEmpty { null },
                )
            }
        } catch (_: JSONException) { null } catch (_: IllegalArgumentException) { null }
    }
}

/** Perguntas que definem o [Style]. As duas primeiras mostram falas de verdade, porque escolher é mais fácil que se descrever. */
class QuizItem(val pt: String, val en: String, vararg val options: Triple<String, String, Style.() -> Style>)

object Quiz {
    private fun toneOf(first: Int, second: Int) = (first + second).let { if (it < 0) Tone.CASUAL else if (it > 0) Tone.FORMAL else Tone.NEUTRAL }

    /** As respostas são as posições escolhidas, na ordem das perguntas. */
    fun result(answers: List<Int>, name: String?): Style {
        var style = Style(tone = toneOf(answers[0] - 1, answers[1] - 1), name = name)
        answers.forEachIndexed { i, chosen -> style = items(name)[i].options[chosen].third(style) }
        return style
    }

    fun items(name: String?): List<QuizItem> = listOfNotNull(
        QuizItem(
            "Quando você chegar, como quer que eu te receba?", "When you show up, how should I greet you?",
            Triple("\"E aí! O que manda?\"", "\"Hey! What's up?\"") { this },
            Triple("\"Oi! Como posso ajudar?\"", "\"Hi! How can I help?\"") { this },
            Triple("\"Olá. Em que posso ajudar?\"", "\"Hello. How may I assist you?\"") { this },
        ),
        QuizItem(
            "E quando eu terminar um pedido seu?", "And when I finish something for you?",
            Triple("\"Fechou! Deixa comigo.\"", "\"Done! I've got you.\"") { this },
            Triple("\"Pronto, lembrete criado.\"", "\"Done, reminder created.\"") { this },
            Triple("\"Lembrete registrado.\"", "\"Your reminder has been recorded.\"") { this },
        ),
        QuizItem(
            "Quando você perguntar algo, que tamanho de resposta prefere?", "When you ask me something, how long should the answer be?",
            Triple("Só o essencial", "Just the essentials") { copy(length = Length.SHORT) },
            Triple("Equilibrada", "Balanced") { copy(length = Length.NORMAL) },
            Triple("Com mais detalhes", "More detailed") { copy(length = Length.LONG) },
        ),
        QuizItem(
            "E o jeito de explicar?", "And how should I explain things?",
            Triple("Simples, com exemplos", "Simply, with examples") { copy(depth = Depth.SIMPLE) },
            Triple("Normal", "Normally") { copy(depth = Depth.NORMAL) },
            Triple("Técnico, com os termos certos", "Technically, with the right terms") { copy(depth = Depth.TECHNICAL) },
        ),
        QuizItem(
            "Posso brincar de vez em quando?", "May I joke around sometimes?",
            Triple("Pode", "Sure") { copy(humor = true) },
            Triple("Melhor não", "I'd rather you didn't") { copy(humor = false) },
        ),
        QuizItem(
            "Quer emojis nas minhas mensagens?", "Would you like emojis in my messages?",
            Triple("Quero", "Yes") { copy(emoji = true) },
            Triple("Não", "No") { copy(emoji = false) },
        ),
        QuizItem(
            "Em que ritmo devo falar em voz alta?", "How fast should I speak out loud?",
            Triple("Calmo", "Calmly") { copy(pace = Pace.CALM) },
            Triple("Normal", "Normally") { copy(pace = Pace.NORMAL) },
            Triple("Rápido", "Quickly") { copy(pace = Pace.FAST) },
        ),
        name?.let {
            QuizItem(
                "Posso te chamar de $it?", "May I call you $it?",
                Triple("Pode", "Yes") { this },
                Triple("Prefiro que não", "I'd rather you didn't") { copy(name = null) },
            )
        },
    )
}

/** Situações em que a AQUILA fala por conta própria. */
enum class Say {
    HELLO, HOW_ARE_YOU, THANKS, BYE, OK, WHO, TIRED, SAD, HAPPY, OPENING, NO_APP, PAUSED, RESUMED, NEXT, PREVIOUS, ALARM, TIMER, REMIND,
    WHEN, WHAT, ALARM_TIME, HOW_LONG, PASSED, NO_REMINDERS, TIME, MUSIC, UNSUPPORTED, SEARCH_WHAT, WHICH_CITY, NO_FAVORITE, DAY,
}

/** Escolhe a frase conforme o [Style], sem repetir a última. Sem questionário respondido, usa sempre a primeira frase neutra. */
class Talker(private val style: () -> Style?, private val random: Random = Random.Default) {
    private val before = mutableMapOf<String, String>()

    /** {0} e {1} são os dados do pedido; {n} é o nome, com a vírgula. */
    fun say(what: Say, lang: Lang, vararg data: String): String {
        val style = style()
        val lines = Lines.of(what, style?.tone ?: Tone.NEUTRAL, lang)
        // as que começam com ~ são brincadeiras
        val line = if (style == null) lines.first() else pick("$what", lines.filter { style.humor || !it.startsWith("~") })
        // uma passada só: o que a pessoa escreveu pode conter {n}
        val text = SLOT.replace(line.removePrefix("~")) { m ->
            when (val key = m.groupValues[1]) { "n" -> style?.name?.let { ", $it" }.orEmpty(); else -> data[key.toInt()] }
        }
        return if (style?.emoji == true) Lines.EMOJI[what]?.let { "$text $it" } ?: text else text
    }

    fun joke(lang: Lang) = pick("joke", if (lang == Lang.PT) Lines.JOKES_PT else Lines.JOKES_EN)

    private fun pick(key: String, from: List<String>): String =
        (from.filter { it != before[key] }.ifEmpty { from }).random(random).also { before[key] = it }

    companion object {
        private val SLOT = Regex("\\{(n|\\d)\\}")
        private val PICTURES = Regex("[\\p{So}\\x{1F3FB}-\\x{1F3FF}\\x{FE0F}\\x{200D}]+")

        /** Sem emojis, para a voz não ler "rosto sorridente". */
        fun spoken(text: String) = text.replace(PICTURES, "").replace(Regex(" +(?=\\n|$)"), "")
    }
}

/** O guia de fala: cada situação em três tons e dois idiomas. */
object Lines {
    val EMOJI = mapOf(
        Say.HELLO to "👋", Say.HOW_ARE_YOU to "😊", Say.DAY to "😊", Say.THANKS to "😊", Say.BYE to "👋", Say.OK to "👍", Say.HAPPY to "🎉", Say.TIRED to "☕",
        Say.SAD to "💙", Say.OPENING to "📱", Say.ALARM to "⏰", Say.TIMER to "⏳", Say.REMIND to "✅", Say.MUSIC to "🎵",
    )

    val JOKES_PT = listOf(
        "Por que o livro de matemática estava triste? Porque tinha muitos problemas.",
        "O que o zero disse para o oito? Que cinto bonito!",
        "Qual é o animal mais antigo do mundo? A zebra, porque ainda é em preto e branco.",
        "O que uma impressora disse para a outra? Essa folha é sua ou é impressão minha?",
        "Por que o computador foi ao médico? Porque estava com vírus.",
        "O que o tomate foi fazer no banco? Tirar extrato.",
        "Por que o relógio foi expulso da biblioteca? Porque não parava de fazer tique-taque.",
    )
    val JOKES_EN = listOf(
        "Why was the math book sad? It had too many problems.",
        "What did zero say to eight? Nice belt!",
        "Why don't scientists trust atoms? Because they make up everything.",
        "Why did the computer go to the doctor? It had a virus.",
        "What do you call a fish with no eyes? A fsh.",
        "Why did the scarecrow win an award? He was outstanding in his field.",
    )

    fun of(what: Say, tone: Tone, lang: Lang): List<String> {
        val lines = ALL.getValue(what)
        return lines[tone.ordinal * 2 + lang.ordinal].split("|")
    }

    /** Na ordem: despojado PT e EN, neutro PT e EN, formal PT e EN. As frases são separadas por barra. */
    private val ALL: Map<Say, List<String>> = mapOf(
        // {0} é o cumprimento: "Oi", "Bom dia"
        Say.HELLO to listOf(
            "{0}{n}! O que manda?|{0}{n}! Bora, no que eu ajudo?|{0}{n}! Tô por aqui. O que vai ser?|~{0}{n}! Eu tava aqui contando bits. Precisa de algo?",
            "{0}{n}! What's up?|{0}{n}! What can I do for you?|{0}{n}! I'm all yours.|~{0}{n}! I was just counting bits. Need anything?",
            "{0}{n}! Como posso ajudar?|{0}{n}! Do que você precisa?|{0}{n}! Pode falar.",
            "{0}{n}! How can I help?|{0}{n}! What do you need?|{0}{n}! Go ahead.",
            "{0}{n}. Em que posso ajudar?|{0}{n}. Como posso ser útil?|{0}{n}. Estou à disposição.",
            "{0}{n}. How may I assist you?|{0}{n}. How can I be of help?|{0}{n}. I am at your service.",
        ),
        Say.HOW_ARE_YOU to listOf(
            "Tudo tranquilo! E você{n}?|De boa por aqui. E aí, como você tá?|~Funcionando sem travar, já é uma vitória! E você{n}?",
            "All good! How about you{n}?|Doing great. You?|~No crashes today, so I call it a win! You{n}?",
            "Tudo certo por aqui. Como posso ajudar?|Tudo bem, e com você{n}?|Tudo funcionando bem. E você, como está?",
            "All good here. How can I help?|I'm fine, and you{n}?|Everything is running well. How are you?",
            "Tudo em ordem, obrigada. E com você{n}?|Estou bem, obrigada por perguntar. Em que posso ajudar?",
            "Very well, thank you. And you{n}?|I am well, thank you for asking. How may I assist you?",
        ),
        Say.DAY to listOf(
            "Por aqui foi de boa, esperando você aparecer. E o seu{n}, como foi?|Meu dia é feito de conversa, então melhorou agora. E o seu{n}?|~Sem travar nenhuma vez, um recorde! E o seu dia{n}?",
            "Pretty chill, waiting for you to show up. How was yours{n}?|My day is made of chats, so it just got better. Yours{n}?|~Not a single crash, a record! How was your day{n}?",
            "Foi tranquilo por aqui. E o seu dia{n}, como foi?|Tudo calmo. Me conta, como foi o seu?",
            "It was quiet here. How was your day{n}?|All calm. Tell me, how was yours?",
            "Transcorreu bem, obrigada. E o seu dia{n}, como foi?|Foi um dia tranquilo. Como foi o seu{n}?",
            "It went well, thank you. How was your day{n}?|A quiet one. How was yours{n}?",
        ),
        Say.THANKS to listOf(
            "Tamo junto{n}!|Imagina!|Por nada{n}, é só chamar!|~De nada! Vou anotar no meu currículo.",
            "Anytime{n}!|No worries!|You got it{n}!|~You're welcome! That's going on my résumé.",
            "De nada!|Por nada{n}!|Que bom que ajudei.",
            "You're welcome!|My pleasure{n}!|Glad I could help.",
            "Disponha{n}.|Foi um prazer ajudar.|Não há de quê{n}.",
            "You are most welcome{n}.|It was my pleasure.|Happy to be of service{n}.",
        ),
        Say.BYE to listOf(
            "Falou{n}! Até mais!|Tchau{n}! Qualquer coisa, grita.|Até! Se cuida{n}!",
            "Later{n}!|Bye{n}! Shout if you need me.|Take care{n}!",
            "Até logo!|Tchau{n}! Até a próxima.|Até mais{n}!",
            "See you!|Bye{n}! Until next time.|See you soon{n}!",
            "Até logo{n}. Tenha um ótimo dia.|Até breve{n}.|Até a próxima{n}. Fico à disposição.",
            "Goodbye{n}. Have a pleasant day.|Until next time{n}.|Goodbye{n}. I remain at your service.",
        ),
        Say.OK to listOf(
            "Fechado!|Beleza{n}!|Show!",
            "Cool!|Sounds good{n}!|Awesome!",
            "Certo.|Combinado{n}.|Tudo bem.",
            "All right.|Okay{n}.|Got it.",
            "Perfeitamente.|Muito bem{n}.|De acordo.",
            "Very well.|Understood{n}.|Certainly.",
        ),
        Say.WHO to listOf(
            "Sou a AQUILA, uma inteligência artificial que vive no seu celular. Não sou gente, mas adoro um papo.",
            "I'm AQUILA, an artificial intelligence living in your phone. Not a person, but I love a good chat.",
            "Eu sou a AQUILA, uma assistente com inteligência artificial. Não sou uma pessoa.",
            "I'm AQUILA, an assistant with artificial intelligence. I'm not a person.",
            "Sou a AQUILA, uma assistente de inteligência artificial. Não sou uma pessoa, mas estou à disposição.",
            "I am AQUILA, an artificial intelligence assistant. I am not a person, but I am at your service.",
        ),
        Say.TIRED to listOf(
            "Poxa{n}, dia puxado, hein? Se der, faz uma pausa. Quer que eu coloque um timer pra você descansar?|Eita, vai com calma{n}. Quer uma música pra relaxar?",
            "Oof{n}, rough day? Take a break if you can. Want me to set a timer so you can rest?|Take it easy{n}. Want some music to unwind?",
            "Parece que o dia foi puxado. Se puder, faça uma pausa. Quer um timer para descansar?|Descansar faz bem{n}. Quer ouvir uma música tranquila?",
            "Sounds like a long day. Take a break if you can. Want a timer to rest?|Rest helps{n}. Would you like some calm music?",
            "Compreendo{n}. Se possível, faça uma pausa. Posso programar um timer para o seu descanso.|Um descanso pode ajudar{n}. Posso pedir uma música tranquila, se desejar.",
            "I understand{n}. If possible, take a break. I can set a timer for your rest.|Some rest may help{n}. I can ask for calm music, if you wish.",
        ),
        Say.SAD to listOf(
            "Poxa{n}, sinto muito. Tem dia que pesa mesmo. Falar com alguém de confiança costuma ajudar. Quer uma música?|Sinto muito{n}. Não precisa segurar tudo sem ajuda. Que tal mandar um oi pra alguém que te faz bem?",
            "Aw{n}, I'm sorry. Some days are heavy. Talking to someone you trust usually helps. Want some music?|I'm sorry{n}. You don't have to carry it all alone. How about texting someone who makes you feel good?",
            "Sinto muito que você esteja assim. Conversar com alguém de confiança pode ajudar. Quer ouvir uma música?|Sinto muito{n}. Dias difíceis acontecem, e pedir apoio a alguém próximo ajuda.",
            "I'm sorry you feel this way. Talking to someone you trust can help. Would you like some music?|I'm sorry{n}. Hard days happen, and leaning on someone close helps.",
            "Lamento que você esteja passando por isso{n}. Conversar com alguém de confiança pode ajudar.|Lamento{n}. Se isso durar, vale procurar o apoio de alguém próximo ou de um profissional.",
            "I am sorry you are going through this{n}. Speaking with someone you trust may help.|I am sorry{n}. If it lasts, consider support from someone close or a professional.",
        ),
        Say.HAPPY to listOf(
            "Aí sim{n}! Adoro ouvir isso!|Boa{n}! Que continue assim!",
            "Yes{n}! Love to hear it!|Nice{n}! Keep it going!",
            "Que bom!|Fico feliz em saber{n}!|Que ótimo{n}!",
            "That's great!|Glad to hear it{n}!|Wonderful{n}!",
            "Fico contente em saber{n}.|Excelente notícia{n}.",
            "I am pleased to hear that{n}.|Excellent news{n}.",
        ),
        Say.OPENING to listOf(
            "Abrindo {0}!|Bora de {0}!|{0} saindo!", "Opening {0}!|{0}, coming up!|Here comes {0}!",
            "Abrindo {0}.|Já estou abrindo {0}.", "Opening {0}.|Opening {0} now.",
            "Abrindo {0}.|{0} será aberto agora.", "Opening {0}.|{0} will open now.",
        ),
        Say.NO_APP to listOf(
            "Procurei aqui e não achei \"{0}\" no celular.|Não achei \"{0}\" por aqui. Será que tem outro nome?", "I looked around and couldn't find \"{0}\" on this phone.|No \"{0}\" here. Maybe it has another name?",
            "Não encontrei \"{0}\" no celular.", "I couldn't find \"{0}\" on this phone.",
            "Não localizei \"{0}\" neste celular.", "I was unable to find \"{0}\" on this phone.",
        ),
        Say.PAUSED to listOf("Pausei!|Pronto, pausado.", "Paused!|There, paused.", "Pausei.|Pausado.", "Paused.|On pause.", "Reprodução pausada.", "Playback paused."),
        Say.RESUMED to listOf("Bora continuar!|Voltando pro som!", "Here we go again!|Back to it!", "Continuando.|Voltando a tocar.", "Resuming.|Playing again.", "Retomando a reprodução.", "Resuming playback."),
        Say.NEXT to listOf("Próxima!|Pulei essa!", "Next!|Skipped that one!", "Próxima.|Passando para a próxima.", "Next one.|Moving to the next one.", "Avançando para a próxima.", "Moving on to the next one."),
        Say.PREVIOUS to listOf("Voltei uma!|De novo a anterior!", "Went back one!|Back to the last one!", "Voltando uma.|Voltando para a anterior.", "Going back one.|Back to the previous one.", "Retornando à anterior.", "Returning to the previous one."),
        Say.ALARM to listOf(
            "Fechou! Alarme para {0}.|Deixa comigo: alarme para {0}.", "Done! Alarm set for {0}.|You're covered: alarm set for {0}.",
            "Alarme para {0}.|Pronto, alarme para {0}.", "Alarm set for {0}.|Done, alarm set for {0}.",
            "Alarme definido para {0}.", "Your alarm has been set for {0}.",
        ),
        Say.TIMER to listOf(
            "Valendo! Timer de {0}.|Timer de {0} na área!", "Go! Timer set for {0}.|{0} on the clock!",
            "Timer de {0}.|Pronto, timer de {0}.", "Timer set for {0}.|Done, timer set for {0}.",
            "Timer de {0} iniciado.", "Your timer for {0} has started.",
        ),
        Say.REMIND to listOf(
            "Fechou! Te lembro {0}: {1}|Deixa comigo! Te aviso {0}: {1}|Anotado! {0}: {1}", "Done! I'll remind you {0}: {1}|Leave it to me! I'll ping you {0}: {1}",
            "Vou lembrar {0}: {1}|Pronto, vou avisar {0}: {1}", "I'll remind you {0}: {1}|Done, I'll let you know {0}: {1}",
            "Lembrete registrado, {0}: {1}|Avisarei {0}: {1}", "Reminder recorded, {0}: {1}|I will remind you {0}: {1}",
        ),
        Say.WHEN to listOf("Beleza, te lembro quando?|Pra quando?", "Sure, when?|When should I ping you?", "Quando devo lembrar?", "When should I remind you?", "Para quando deseja o lembrete?", "When would you like to be reminded?"),
        Say.WHAT to listOf("Te lembro do quê?", "Remind you of what?", "Do que devo lembrar?", "What should I remind you about?", "Qual é o assunto do lembrete?", "What would you like to be reminded of?"),
        Say.ALARM_TIME to listOf("Que horas eu te chamo?", "What time should I wake you?", "Para que horas?", "For what time?", "Para qual horário?", "For what time would you like it?"),
        Say.HOW_LONG to listOf("Quanto tempo?", "How long?", "De quanto tempo?", "For how long?", "Qual a duração desejada?", "What duration would you like?"),
        Say.PASSED to listOf("Opa, esse horário de hoje já passou. Me diz outro?", "Oops, that time already passed today. Got another one?", "Esse horário de hoje já passou. Diga outro.", "That time has already passed today. Try another one.", "Esse horário de hoje já passou. Poderia informar outro?", "That time has already passed today. Could you give another one?"),
        Say.NO_REMINDERS to listOf("Tá limpo, nenhum lembrete!|~Nenhum lembrete. Que vida organizada!", "All clear, no reminders!|~No reminders. Look at you, all organized!", "Você não tem lembretes.", "You have no reminders.", "Não há lembretes registrados.", "There are no reminders on record."),
        Say.TIME to listOf("Agora são {0}!|São {0}.", "It's {0}!|It's {0} now.", "São {0}.", "It's {0}.", "São {0}.", "It is {0}."),
        Say.MUSIC to listOf(
            "Pedi {0} no {1}. Solta o som!|{0} no {1}, pedido feito!", "Asked {1} for {0}. Turn it up!|{0} on {1}, request sent!",
            "Pedi {0} no {1}.|Pronto, pedi {0} no {1}.", "Asked {1} for {0}.|Done, asked {1} for {0}.",
            "Solicitei {0} no {1}.", "I have asked {1} for {0}.",
        ),
        // o aviso de privacidade é igual em todos os tons
        Say.UNSUPPORTED to listOf(
            "Putz, isso eu ainda não faço, e o pedido não saiu do celular. Se era uma pergunta, comece com \"pesquisa\".", "Oops, I can't do that yet, and your request didn't leave this phone. If it was a question, start with \"search\".",
            "Isso eu ainda não faço, e o pedido não saiu do celular. Se era uma pergunta, comece com \"pesquisa\".", "I can't do that yet, and your request didn't leave this phone. If it was a question, start with \"search\".",
            "Ainda não realizo essa ação, e o pedido não saiu do celular. Se era uma pergunta, comece com \"pesquisa\".", "I am not able to do that yet, and your request did not leave this phone. If it was a question, start with \"search\".",
        ),
        Say.SEARCH_WHAT to listOf("Pesquisar o quê?", "Search for what?", "O que devo pesquisar?", "What should I look up?", "O que deseja que eu pesquise?", "What would you like me to look up?"),
        Say.WHICH_CITY to listOf("Em que cidade?", "Which city?", "De qual cidade?", "For which city?", "De qual cidade deseja a previsão?", "For which city would you like the forecast?"),
        Say.NO_FAVORITE to listOf(
            "Ainda não peguei seu gosto. Me pede umas músicas primeiro!", "I don't know your taste yet. Ask me for a few songs first!",
            "Ainda não sei do que você gosta. Peça algumas músicas primeiro.", "I don't know what you like yet. Ask me for some music first.",
            "Ainda não conheço suas preferências. Peça algumas músicas primeiro.", "I do not know your preferences yet. Please ask for some music first.",
        ),
    )

    /** Para a conversa quando não há nenhuma IA disponível: ela ouve, sem inventar e sem pesquisar. */
    fun chat(lang: Lang) = if (lang == Lang.PT) "Estou te ouvindo. Me conta mais. Se quiser que eu procure algo, comece com \"pesquisa\"."
    else "I'm listening. Tell me more. If you want me to look something up, start with \"search\"."

    /** Sintomas que não podem esperar: sem conversa e sem diagnóstico. */
    fun urgent(lang: Lang) = if (lang == Lang.PT)
        "Isso pode ser uma emergência, e eu não consigo avaliar. Ligue agora para o SAMU, no 192, ou vá ao pronto-socorro mais próximo. Se puder, fique com alguém por perto."
    else "This could be an emergency, and I can't assess it. Call your local emergency number now, or go to the nearest emergency room. In Brazil, call 192. If you can, have someone stay with you."

    /** Igual em qualquer tom: aqui não cabe estilo. */
    fun crisis(lang: Lang) = if (lang == Lang.PT)
        "Sinto muito que você esteja passando por isso. Você não precisa enfrentar isso sem ajuda. O CVV conversa com você de graça, a qualquer hora: ligue 188 ou acesse cvv.org.br. " +
            "Se você corre perigo agora, ligue 192 ou fique perto de alguém de confiança."
    else "I'm really sorry you're going through this. You don't have to face it alone. Please reach out now: findahelpline.com lists free helplines by country. " +
        "In Brazil, call 188 at any hour. If you are in danger right now, call your local emergency number or stay close to someone you trust."
}
