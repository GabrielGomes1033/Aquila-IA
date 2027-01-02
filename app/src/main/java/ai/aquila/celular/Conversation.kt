package ai.aquila.celular

import kotlin.random.Random

/** O assunto de uma conversa e o que dizer conforme ela continua: [steps] são os passos, na ordem. {w} é de quem se fala ("sua mãe"). */
enum class Theme(val heavy: Boolean, vararg val steps: List<String>) {
    LOSS(true,
        listOf("Dá para sentir o carinho. Como era {w}?", "Deve estar fazendo muita falta. Que lembrança boa você guarda?"),
        listOf("Esse carinho não some. Sentir falta faz parte de ter gostado muito."),
        listOf("Não tem prazo para passar, e tudo bem chorar. Tem alguém por perto com quem você possa conversar hoje?")),
    SAD(true,
        listOf("Obrigada por me contar. Faz tempo que você está assim?", "Sinto muito. O que mais tem pesado?"),
        listOf("Deve ser cansativo carregar isso. Tem alguém de confiança com quem você possa falar hoje?"),
        listOf("Às vezes ajuda fazer uma coisa pequena: um banho, um copo de água, uma volta curta."),
        listOf("Se isso durar muitos dias, vale procurar um profissional. Enquanto isso, pode falar comigo.")),
    FIGHT(true,
        listOf("Dá para entender por que isso doeu. O que você queria que {w} soubesse?", "Dá para entender por que isso doeu. O que pesou mais?"),
        listOf("Faz sentido você ter ficado assim. Numa conversa, dizer \"eu me senti assim\" costuma funcionar melhor do que \"você fez isso\"."),
        listOf("Quando a cabeça esfriar, uma conversa curta e calma já pode ajudar. Você prefere tentar hoje ou deixar para outro dia?")),
    HEALTH(true,
        listOf("Que chato. Deu para descansar um pouco?", "Desde quando {w} está assim?"),
        listOf("Anote quando começou e o que mudou desde então: isso ajuda muito numa consulta."),
        listOf("Se não melhorar, procure atendimento. Para não esquecer o remédio, me peça um lembrete com a hora.")),
    WORK(true,
        listOf("Isso desgasta mesmo. Como você ficou depois disso?"),
        listOf("Dá para entender a vontade de mudar. Antes de decidir, o que você precisaria garantir primeiro?"),
        listOf("Você merece respeito no trabalho. O que deixaria a semana um pouco mais leve?")),
    MONEY(true,
        listOf("Conta apertada tira o sossego. Qual delas é a mais urgente?"),
        listOf("Listar o que entra e o que sai já alivia, porque mostra por onde começar."),
        listOf("Um passo por vez. Se ajudar, me peça um lembrete para o dia do vencimento.")),
    NERVOUS(true,
        listOf("Esse medo é comum. O que costuma te acalmar?"),
        listOf("Treinar em voz alta ajuda bastante, e cada vez fica mais fácil."),
        listOf("Não precisa sair perfeito: basta mostrar o que você já sabe. Estou torcendo por você.")),
    SETBACK(true,
        listOf("Dá para entender a frustração. O que foi mais difícil?"),
        listOf("Um resultado não mede o seu valor, nem o esforço que você fez."),
        listOf("Com calma, o que dá para fazer diferente na próxima?")),
    ANGER(true,
        listOf("Faz sentido sentir isso. Qual foi a gota d'água?"),
        listOf("Dar uma volta ou respirar fundo antes de responder costuma ajudar."),
        listOf("Passou um pouco? Se quiser, continua: desabafar também esvazia.")),
    SLEEP(true,
        listOf("De noite, tudo parece maior. Anotar num papel o que preocupa ajuda a cabeça a soltar."),
        listOf("Deixa essa parte para amanhã. Se quiser, me peça um lembrete e tira isso da cabeça agora."),
        listOf("Tenta largar a tela e respirar devagar. Uma música calma também pode ajudar.")),
    MISSING(true,
        listOf("Dá para ver o carinho. Como é {w}?", "Que lembrança boa de guardar. O que mais vem à cabeça?"),
        listOf("Mesmo de longe, uma ligação aproxima. Faz tempo que vocês não se falam?"),
        listOf("Que tal mandar uma mensagem hoje? Se preferir, me peça um lembrete para ligar.")),
    TROUBLE(true,
        listOf("Que dor de cabeça. Dá para resolver alguma parte ainda hoje?"),
        listOf("Uma coisa de cada vez. Qual seria a primeira?"),
        listOf("Se ajudar, me peça um lembrete, para essa não escapar.")),
    TIRED(true,
        listOf("Imagino. O que tomou mais tempo?"),
        listOf("Agora é a sua hora. O que te ajuda a relaxar?"),
        listOf("Se quiser descansar sem se preocupar com a hora, me peça um timer.")),
    GOOD(false,
        listOf("Que bom! E como você está se sentindo?"),
        listOf("E agora, qual é o próximo passo?"),
        listOf("Que venham os próximos passos!")),
    PLAN(false,
        listOf("Que delícia! Qual parte você mais espera?"),
        listOf("Boa companhia muda tudo. Já deixou tudo preparado?", "Já deixou tudo preparado?"),
        listOf("Se tiver algo que não pode esquecer, me peça um lembrete.")),
    LOVE(false,
        listOf("Ai, que frio na barriga bom! O que mais te encanta nessa pessoa?"),
        listOf("E você pensa em contar o que sente?"),
        listOf("Vai com calma: uma conversa leve já é um ótimo começo.")),
    FOOD(false,
        listOf("Já deu vontade! Foi para alguma ocasião ou só pelo gosto?"),
        listOf("Dividir deixa tudo mais gostoso. Alguém já provou?"),
        listOf("Qual vai ser a próxima receita?")),
    SPORT(false,
        listOf("Jogo mexe com a gente mesmo. Você assistiu até o fim?"),
        listOf("O próximo é outra história. Já sabe quando é?")),
    PET(false,
        listOf("Bicho em casa muda tudo! Qual é a maior arte que {w} já fez?", "Bicho em casa muda tudo! Já tem nome?"),
        listOf("Dá trabalho, mas a companhia compensa, não é?")),
    HOBBY(false,
        listOf("Que interessante. E do que você mais gostou até agora?"),
        listOf("É bom ter um tempo só seu. Depois me conta como continua.")),
    /** Assunto que ela não conhece. */
    TALK(false,
        listOf("Entendo. O que mais mexeu com você nisso?", "E o que você pensa disso agora?"),
        listOf("Faz sentido. E daqui para a frente, como você imagina?"),
        listOf("Gosto de ouvir você contar. Tem mais alguma coisa nessa história?")),
    LIGHT(false,
        listOf("E o resto do dia, como está indo?"),
        listOf("Tem algum plano para mais tarde?"),
        listOf("Se quiser companhia, posso contar uma curiosidade ou uma história."));
}

/**
 * Dá continuidade à conversa sem uma IA: lembra do assunto, de quem se fala e de quantas vezes já respondeu. Só em português.
 * Nada vai para o banco de dados: o assunto vive com a tela aberta. Nenhuma fala inventa fatos sobre a pessoa.
 */
object Conversation {
    data class Thread(val theme: Theme, val who: String? = null, val step: Int = 0, val area: Area? = null,
        /** A conversa é sobre o que aconteceu com [who], e não com quem fala. */
        val near: Boolean = false,
    ) {
        fun save() = "$theme|$step|${area?.name.orEmpty()}|${if (near) "1" else ""}|${who.orEmpty()}"
        companion object {
            fun load(text: String?): Thread? {
                val (theme, step, area, near, who) = text?.split('|', limit = 5)?.takeIf { it.size == 5 } ?: return null
                return Thread(Theme.entries.find { it.name == theme } ?: return null, who.ifEmpty { null }, step.toIntOrNull() ?: 0, Area.entries.find { it.name == area }, near == "1")
            }
        }
    }
    class Turn(val text: String, val thread: Thread?)

    const val KIN = "(?:ex-?|melhor )?(?:mae|pai|irma|irmao|filh[oa]|av[oo]|ti[oa]|prim[oa]|sobrinh[oa]|net[oa]|afilhad[oa]|compadre|comadre|padrinho|madrinha|padrasto|madrasta|nora|genro|entead[oa]|bebe|sogr[oa]|cunhad[oa]|marido|esposa|mulher|namorad[oa]|noiv[oa]|ex|amig[oa]|chefe|vizinh[oa]|professora?|colega|cachorr[oa]|cachorrinh[oa]|gat[oa]|gatinh[oa]|passarinho|v[oo])"
    private val RELATION = Regex("\\b(meu|minha) ($KIN)\\b")
    /** Uma boa iniciativa no meio de um problema. */
    private val ACT = Regex("\\b(?:vou|quero|queria|pensei em|penso em|pensando em) (?:tentar )?(?:ligar|conversar|falar com|pedir desculpas?|mandar (?:uma )?mensagem|procurar el[ea])\\b")
    private val STOP = Regex("\\b(?:nao quero (?:mais )?(?:falar|conversar)(?: mais)?(?: (?:disso|sobre isso|nisso|agora))?|(?:vamos )?mud(?:ar|a|emos) de assunto|outro assunto)\\b")
    private val UNSURE = Regex("^(?:eu )?(?:nao sei(?: (?:dizer|ainda|explicar|nao))?|sei la|nem sei|talvez|mais ou menos|depende)$")
    private val BETTER = Regex("\\b(?:fi(?:z|zemos) as pazes|deu (?:tudo )?certo|melhor(?:ou|ei)|ja passou|resolv(?:i|eu|emos)|(?:estou|to|tou) (?:bem )?melhor|pediu desculpas?)\\b")
    private val WORSE = Regex("\\b(?:queim(?:ou|ad[oa])|estrag(?:ou|ad[oa])|ruim|horrivel|pessim[oa]|deu (?:tudo )?errado|nao deu certo|choveu|cancel\\w+)\\b")
    private val DOWN = Regex("\\b(?:nao|nunca|nada|ninguem|brav[oa]|chat[oa]|ruim|pior|triste|medo|dificil|sem|demor\\w+)\\b")
    private const val LEAD = "^(?:(?:hoje|ontem|agora|ja|ai|entao|eu|nossa|poxa|finalmente) )*"
    /** Sem conhecer o assunto, vale o jeito da frase: queixa, desejo, plano, algo que aconteceu, um costume. A ordem importa. */
    private val SHAPES = listOf(
        Regex("\\b(?:nao|nunca|ninguem|odeio|detesto|pior|ruim|horrivel|chat[oa]|dificil|correria|demor\\w+)\\b") to
            listOf("Isso deve incomodar. O que você gostaria que fosse diferente?", "Não parece fácil. Faz tempo que é assim?", "Entendo. O que mais te incomoda nisso?"),
        Regex("$LEAD(?:quero|queria|gostaria|pretendo|sonho|(?:(?:es)?tou|to) (?:querendo|pensando|com vontade))\\b") to
            listOf("Boa vontade já é um começo. O que falta para isso acontecer?", "E o que fez você querer isso agora?", "Gostei da ideia. Qual seria o primeiro passo?"),
        Regex("$LEAD(?:vou|vamos|amanha|semana que vem|mes que vem)\\b") to
            listOf("E como você está se sentindo com isso?", "Boa! Depois me conta como foi.", "E já está tudo combinado?"),
        Regex("$LEAD(?:acho|penso|acredito|parece)\\b") to listOf("O que faz você pensar assim?", "Faz tempo que você pensa nisso?", "E isso te deixa como?"),
        Regex("$LEAD(?:fui|fiz|vi|sai|vim|tive|fomos|fizemos|saimos|(?!rei\\b|lei\\b|sei\\b)[a-z]{2,}(?:ei|amos|emos|imos)|(?:comi|bebi|vendi|corri|li|ouvi|recebi|esqueci|perdi|aprendi|escrevi|decidi|descobri|consegui|senti|dormi))\\b") to
            listOf("E como foi?", "E como você se sentiu?", "Hum, me conta mais."),
        Regex("$LEAD(?:(?:es)?tou|to|ando|tenho|sou|gosto|adoro|amo|sinto|me sinto)\\b") to listOf("E como tem sido para você?", "Hum, me conta mais um pouco?", "E como você se sente com isso?"),
        Regex("^(?:(?:hoje|ontem) )?(?:os?|as?|meus?|minhas?|nossos?|nossas?) ") to listOf("E como você ficou com isso?", "Entendo. E como isso tem sido para você?", "Entendi. Quer me contar mais?"),
    )
    /** Começos que ligam a frase à anterior: "foi por causa de dinheiro" ainda é sobre a briga. */
    private val LINK = Regex("^(?:e|mas|porque|por causa|foi|era|eram|foram|el[ea]s?|iss[oa]|ai|entao|so que|nem|ficou|ficaram|deu|veio|chegou|falta|faltou|estava|doeu|achei el[ea])\\b|\\b(?:com|d|n|para |pra |por )?el[ea]s?$")
    /** Começos que costumam ligar, mas perdem para um assunto bem claro: "já sei o que vou vestir". */
    private val LOOSE_LINK = Regex("^(?:ja|ainda|depois|tambem|acho que)\\b")
    /** "caiu umas três vezes": falta dizer quem, porque a frase anterior já disse. */
    private val ELLIPSIS = Regex("^(?!(?:museu|judeu|ateu|europeu|liceu|pneu|grou|estou|tou|vou|sou|dou|meu|seu|teu|eu|choveu|ventou|esfriou|esquentou|nevou|garoou)\\b)(?:[a-z]{2,}(?:ou|eu|iu)|fica|custa|parece|eram?)\\b")
    /** O que combina com cada assunto pesado e não o encerra. */
    private val NEAR = mapOf(
        Theme.LOSS to setOf(Area.GRIEF, Area.FAMILY, Area.PETS, Area.FEELING, Area.FRIENDS), Theme.SAD to setOf(Area.FEELING, Area.LOVE, Area.FRIENDS, Area.FAMILY, Area.TIRED),
        Theme.FIGHT to setOf(Area.FAMILY, Area.LOVE, Area.FRIENDS, Area.FEELING), Theme.HEALTH to setOf(Area.HEALTH, Area.TIRED, Area.FEELING),
        Theme.WORK to setOf(Area.WORK, Area.FEELING, Area.TIRED), Theme.MONEY to setOf(Area.MONEY, Area.FEELING), Theme.NERVOUS to setOf(Area.FEELING, Area.WORK, Area.STUDY),
        Theme.SETBACK to setOf(Area.STUDY, Area.FEELING), Theme.ANGER to setOf(Area.FEELING), Theme.SLEEP to setOf(Area.TIRED, Area.FEELING), Theme.MISSING to setOf(Area.FAMILY, Area.LOVE, Area.FRIENDS, Area.FEELING),
        Theme.TIRED to setOf(Area.TIRED, Area.WORK, Area.FEELING), Theme.TROUBLE to setOf(Area.TROUBLE, Area.TRAFFIC, Area.TECH, Area.HOME, Area.MONEY), Theme.PLAN to setOf(Area.PARTY, Area.TRAVEL, Area.STUDY, Area.HOME), Theme.LOVE to setOf(Area.LOVE),
        Theme.FOOD to setOf(Area.FOOD), Theme.SPORT to setOf(Area.SPORT), Theme.PET to setOf(Area.PETS), Theme.HOBBY to setOf(Area.LEISURE, Area.SPORT, Area.STUDY),
    )
    /** Entendeu o tom, mas não o assunto. */
    private val ECHO = mapOf(
        Mood.GOOD to listOf("Que bom ouvir isso!", "Que legal! E o que veio depois?", "Gostei de saber. Continua."),
        Mood.BAD to listOf("Puxa, que situação. E agora?", "Imagino como foi. Você está bem?", "Sinto muito. Quer contar melhor?"),
        Mood.PLAIN to listOf("Hum, e aí?", "Certo, estou acompanhando. Continua.", "Entendi. Me conta mais um pouco?"),
    )
    private const val SURE = .6f
    /** Alegria ou pena na hora errada incomoda mais do que uma resposta neutra. */
    private const val CLEAR = .75f
    private const val CHEER = .85f
    private val HURT = Regex("\\b(?:dor(?:es)?|do[ei]\\w*|sangr\\w*|doente|febre|internad[oa]|morr\\w+|faleceu|pior\\w*|acidente|cancer|tumor|sumiu|perdi|quebrou|esquec\\w+)\\b")
    private val EASED = Regex("\\b(?:passou|sem|parou|sumiu a|melhor\\w*|benigno|curad[oa]|nao (?:doi|sinto)|acabou)\\b")
    private val CLOSING = listOf("Estou aqui, pode falar no seu tempo.", "Obrigada por dividir isso comigo.", "Se quiser mudar de assunto, também pode.")

    enum class Owner { ME, NEAR, OTHER }
    private val PET = Regex("cachorr|gat[oa]|gatinh|passarinho")
    private val KINS = "(?:$KIN|pais|filh[oa]s|irmaos|irmas|amig[oa]s|net[oa]s|sogros|tios|primos)"
    // "minha filha está...", "acho que meu marido...", "o carro do meu tio...", "no aniversário do meu compadre"
    private val NEAR_FIRST = Regex("^(?:(?:hoje|ontem|amanha|agora|nossa|ai|poxa|olha|sabe|entao|e|mas|acho que|parece que|soube que|sabia que|finalmente) )*(?:o |a )?(?:meus?|minhas?) (?:\\w+ )?$KINS\\b(?! (?:e eu|e a gente)\\b)")
    private val NEAR_OWNS = Regex("^(?:(?:hoje|ontem|amanha|e|foi) )*(?:(?:o|a|os|as) )?(?!cuid|saudade)\\w+ d(?:o|a|os|as|e) (?:meus?|minhas?) $KINS\\b|\\b(?:aniversario|casamento|festa|formatura|batizado|noivado|velorio|enterro|show|jogo|apresentacao|inauguracao) d(?:o|a|os|as|e) (?:meus?|minhas?) $KINS\\b")
    private val ME = Regex("\\b(?:noss[oa]s?|me|mim|comigo|a gente|nos|conosco)\\b")
    private val MINE = Regex("\\b(?:eu|meus?|minhas?)\\b|^(?:(?:hoje|ontem|agora|ja|ai|entao|nossa|poxa|finalmente|nao) )*(?:estou|to|tou|ando|tenho|sou|vou|quero|queria|preciso|gosto|adoro|amo|odeio|sinto|acho|fui|fiz|tive|sai|vim|(?!rei\\b|lei\\b)[a-z]{2,}ei|comi|bebi|vendi|corri|li|ouvi|recebi|perdi|consegui|dormi|cai|bati)\\b")

    /** De quem é a notícia: de quem fala, de alguém próximo ou de mais ninguém. */
    fun owner(text: String): Owner {
        val f = plain(text)
        val saudade = Regex("\\b(?:saudades?|falta) d").containsMatchIn(f)
        if (!ME.containsMatchIn(f) && !saudade && (NEAR_FIRST.containsMatchIn(f) || NEAR_OWNS.containsMatchIn(f))) return Owner.NEAR
        return if (ME.containsMatchIn(f) || MINE.containsMatchIn(f)) Owner.ME else Owner.OTHER
    }

    /** O pior não aconteceu: "meu chefe nem reclamou", "ainda bem que não caiu em ninguém". */
    private val RELIEF = Regex("\\b(?:ainda bem|por sorte|felizmente|escap(?:ei|ou|amos) (?:por pouco|de)|(?:foi )?so (?:um|o) susto|nem (?:reclamou|brigou|doeu|percebeu|notou|cobrou|precisou|descontou|xingou|ficou brav[oa])|(?:ninguem|nao) (?:se )?(?:machucou|feriu)|nao (?:foi|era) (?:nada )?grave)\\b")
    private val RELIEVED = listOf("Ufa, ainda bem!", "Que alívio! Podia ter sido pior.", "Que sorte! Um peso a menos.")

    /** O que dizer quando a notícia é de alguém próximo. {w}: "sua filha"; {e}: "ela". */
    private val NEARBY: Map<Area, Map<Mood, List<String>>> = mapOf(
        Area.STUDY to mapOf(
            Mood.GOOD to listOf("Que orgulho de {w}! Como {e} comemorou?", "Que conquista! Tanto esforço valeu a pena."),
            Mood.BAD to listOf("Dá para entender {w}. Um carinho seu já ajuda. O que costuma acalmar {e}?", "Tomara que dê tudo certo para {e}. Você consegue dar uma força nos estudos?"),
            Mood.PLAIN to listOf("Que bom que {e} estuda. Está gostando?", "Dedicação não falta! E você, dá uma força?")),
        Area.WORK to mapOf(
            Mood.GOOD to listOf("Que bom para {w}! {e} deve ter ficado feliz.", "Merecido! Como {e} recebeu a notícia?"),
            Mood.BAD to listOf("Que fase difícil para {w}. Como {e} está lidando?", "Poxa, tomara que as coisas melhorem para {e}."),
            Mood.PLAIN to listOf("E {e} gosta do que faz?", "E como {w} está com essa fase?")),
        Area.HEALTH to mapOf(
            Mood.GOOD to listOf("Que alívio! Como {w} está agora?", "Que notícia boa! Tomara que {e} siga firme."),
            Mood.BAD to listOf("Isso preocupa. Alguém acompanha {w} no médico?", "Tomara que {e} melhore logo. Faz tempo que está assim?"),
            Mood.PLAIN to listOf("E como {w} está hoje?", "Que bom que {e} tem você por perto.")),
        Area.DREAM to mapOf(
            Mood.GOOD to listOf("Que notícia boa! Você vai acompanhar {w} nessa?", "Que bom ver {e} correndo atrás do que quer!"),
            Mood.BAD to listOf("Que pena. Seu apoio deve contar muito para {e}.", "Tomara que {e} não desista."),
            Mood.PLAIN to listOf("E o que você acha dessa ideia?", "Que plano bonito. {w} já começou?")),
        Area.TECH to mapOf(
            Mood.GOOD to listOf("Que bom! {w} pegou o jeito.", "Boa! E foi você que ajudou?"),
            Mood.BAD to listOf("Ai, que chato para {e}. Deu para resolver?", "Poxa. {w} precisava muito disso?"),
            Mood.PLAIN to listOf("Que graça! E você ajuda {e}?", "Cada um no seu tempo. {w} está gostando?")),
        Area.PARTY to mapOf(
            Mood.GOOD to listOf("Que gostoso! A festa estava animada?", "Festa boa! Quem você encontrou lá?"),
            Mood.BAD to listOf("Ah, que pena. Como {w} ficou?", "Poxa. Tomara que a próxima seja melhor."),
            Mood.PLAIN to listOf("E como foi? Estava animado?", "Que bom! {w} gostou da festa?")),
        Area.TRAFFIC to mapOf(
            Mood.GOOD to listOf("Que bom para {w}! Você já deu uma volta?", "Boa! {e} deve estar feliz da vida."),
            Mood.BAD to listOf("Que susto! {w} está bem?", "Que dor de cabeça para {e}. Já se resolveu?"),
            Mood.PLAIN to listOf("E {w} está contente?", "Legal. E você, costuma andar com {e}?")),
        Area.SPORT to mapOf(
            Mood.GOOD to listOf("Que orgulho de {w}! Você estava lá torcendo?", "Aí sim! {e} deve ter vibrado muito."),
            Mood.BAD to listOf("Faz parte. Como {w} ficou depois?", "Poxa. Um abraço seu já ajuda."),
            Mood.PLAIN to listOf("Que dedicação! Você costuma assistir?", "Que legal. Faz tempo que {e} gosta disso?")),
        Area.FRIENDS to mapOf(
            Mood.GOOD to listOf("Que bom para {w}! Amizade faz bem.", "Que gostoso ver {e} bem acompanhado."),
            Mood.BAD to listOf("Coitado do coração! {w} quis conversar sobre isso?", "Briga de amizade dói. {e} contou o que aconteceu?"),
            Mood.PLAIN to listOf("E {w} tem muitos amigos?", "Entendi. E o que você acha?")),
        Area.KIDS to mapOf(
            Mood.GOOD to listOf("Que fofura! Como você ficou na hora?", "Que orgulho! Esses momentos passam rápido."),
            Mood.BAD to listOf("Parte o coração. {e} contou o que aconteceu?", "Um colo e um tempo juntos ajudam. Isso acontece sempre?"),
            Mood.PLAIN to listOf("Criança dá trabalho e alegria, não é?", "Criança muda a rotina toda, não é?")),
        Area.FEELING to mapOf(
            Mood.GOOD to listOf("Que bom saber que {w} está bem!", "Ver quem a gente gosta feliz faz bem, não é?"),
            Mood.BAD to listOf("Que pena. {w} quis conversar sobre isso?", "Às vezes só ficar por perto já ajuda. O que será que aconteceu?"),
            Mood.PLAIN to listOf("E você sabe o motivo?", "Entendi. E como {w} costuma ser?")),
        Area.SHOPPING to mapOf(
            Mood.GOOD to listOf("Que bom! {w} gostou?", "Boa compra! {e} já queria faz tempo?"),
            Mood.BAD to listOf("Que chateação para {e}. Dá para trocar?", "Poxa. {w} já reclamou na loja?"),
            Mood.PLAIN to listOf("E é para {e} mesmo ou é presente?", "Entendi. E você, gostou?")),
        Area.TRAVEL to mapOf(
            Mood.GOOD to listOf("Que delícia! E você, ficou com vontade de ir junto?", "Que bom para {w}! Vai trazer lembrança?"),
            Mood.BAD to listOf("Que frustração para {w}. Já resolveram?", "Poxa. Tomara que {e} consiga ir depois."),
            Mood.PLAIN to listOf("E {w} volta quando?", "Tomara que seja uma boa viagem. Você vai junto?")),
    )
    private val NEARBY_ANY = mapOf(
        Mood.GOOD to listOf("Que bom para {w}! E você, como ficou com a notícia?", "Que notícia boa! {e} deve estar contente."),
        Mood.BAD to listOf("Poxa, que situação difícil para {w}. Como {e} está?", "Que situação. Tomara que se resolva logo para {e}."),
        Mood.PLAIN to listOf("E o que você acha disso?", "E como {w} está?"),
    )

    /** De quem a pessoa fala, com os acentos dela: "minha mãe" vira "sua mãe". */
    fun who(text: String): String? = RELATION.find(fold(text))?.let { m ->
        (if (m.groupValues[1] == "meu") "seu " else "sua ") + text.substring(m.groups[2]!!.range).lowercase().let { ACCENTS[it] ?: if (it == "avo" || it == "vo") (if (m.groupValues[1] == "meu") "avô" else "avó") else it }
    }
    /** Quem digita sem acento também lê o nome certo. */
    private val ACCENTS = mapOf("mae" to "mãe", "irma" to "irmã", "irmao" to "irmão")

    /** Uma parte de conversa que, sozinha, pareceria um assunto de pesquisa: "por causa de dinheiro", depois de "o que aconteceu?". */
    fun continues(text: String): Boolean {
        val f = plain(text)
        // "os médicos não sabem o que é"
        if ('?' !in text && Regex("^(?:os?|as?|meus?|minhas?|ninguem) (?:\\w+ ){0,2}nao ").containsMatchIn(f)) return true
        if ('?' in text || Sorter.asksFor(f.replace("por causa", "").trim())) return false
        if (ELLIPSIS.containsMatchIn(f)) return true
        // alguém fez ou aconteceu algo: "o guincho demorou três horas"
        if (f.split(' ').size >= 3 && Regex("^(?:os?|as?|uns?|umas?|meus?|minhas?) .*\\b\\w{2,}(?:ou|eu|iu|ava|avam|aram|eram|iram)\\b|^(?:deu|teve|era|tinha|falta|faltou) ").containsMatchIn(f)) return true
        if (Regex("^(?:porque|por causa|d[aeo]s?|com|sem|n[ao]s?|numa?|para|pra|foi|foram|sao|era|eram|ficou|fico|fiquei|faz|ha|desde|ainda|ja|so|doeu|mas|e|muit[oa]s?|el[ea]s?|a gente|nos|quase|tambem)\\b").containsMatchIn(f)) return true
        // "Albert Einstein" é assunto, e "saudade" é resposta
        return f.split(' ').size <= 2 && text.trim().split(' ').drop(1).none { it.firstOrNull()?.isUpperCase() == true }
    }

    /** A rede tem certeza de que a pessoa está contando algo, e não pedindo uma pesquisa. */
    fun tells(text: String, sure: Float = .6f): Boolean {
        val f = plain(text)
        if ('?' in text || f.split(' ').size < 3 || Sorter.asksFor(f) || !TELLS.containsMatchIn(f)) return false
        return Mind.read(text)?.let { it.area != null && (it.sure >= sure || SAYS.containsMatchIn(f)) } == true
    }
    /** Uma frase tem um verbo ou alguém; "benefícios do chá verde" não. */
    private val TELLS = Regex("\\b(?:eu|meus?|minhas?|a gente|nos|(?:es)?tou|to|e|esta|ta|estava|tava|foi|era|ficou|vai|tem|falta|faltou|deu|veio|chegou|[a-z]{2,}(?:ei|ou|eu|iu|aram|eram|iram|ava|ndo))\\b")

    /** "o vizinho novo é muito educado": afirma algo de alguém próximo, mesmo sem um assunto claro. */
    private val SAYS = Regex("^(?:(?:hoje|ontem) )?(?:eu|meus?|minhas?|a gente|[oa]s? (?:vizinh|porteir|motorist|professor|medic|moc|rapaz|chefe|patra)\\w*)\\b")

    fun reply(text: String, before: Thread?, random: Random = Random.Default): Turn {
        val f = plain(text)
        if (STOP.containsMatchIn(f)) return Turn("Tudo bem, a gente muda de assunto. Quer uma curiosidade, uma história ou só companhia?", null)
        val subject = SmallTalk.find(text)
        val theme = subject?.theme
        val who = who(text) ?: before?.who
        // "ele treina todo dia" continua o assunto; "meu sobrinho..." pode ser outro
        val first = Mind.read(text)
        val linked = LINK.containsMatchIn(f) || ELLIPSIS.containsMatchIn(f) || LOOSE_LINK.containsMatchIn(f) && !(first?.area != null && first.sure >= .8f)
        val read = if (linked && before?.area != null) Mind.read(text, before.area) else first
        val area = read?.area?.takeIf { read.sure >= SURE }
        val tone = read?.let {
            when {
                // "passei na prova" e "comprei um tênis" já são boa notícia
                subject?.theme == Theme.GOOD && it.tone != Mood.BAD && !HURT.containsMatchIn(f) -> Mood.GOOD
                // a rede não comemora dor, doença ou perda, por mais certeza que tenha
                it.tone == Mood.GOOD && HURT.containsMatchIn(f) -> if (EASED.containsMatchIn(f)) Mood.GOOD else Mood.BAD
                it.clear >= (if (it.tone == Mood.GOOD) CHEER else CLEAR) -> it.tone
                DOWN.containsMatchIn(f) -> Mood.BAD
                else -> Mood.PLAIN
            }
        }
        /** Só uma frase escrita para aquilo vale mais do que a leitura da rede. */
        val known = subject != null && !subject.soft && subject.theme != Theme.GOOD || subject?.own == true
        val owner = owner(text)
        if ('?' !in text && RELIEF.containsMatchIn(f) && !Regex("\\b(?:morr\\w+|faleceu)\\b").containsMatchIn(f)) return Turn(SmallTalk.pick(RELIEVED, random), Thread(Theme.LIGHT, who, 0, before?.area))
        // "minha filha está com medo da prova": a conversa é sobre ela
        val follows = (before?.near == true && linked && Regex("^(?:(?:e|mas|hoje|ontem|ai|agora) )*el[ea]s?\\b").containsMatchIn(f) || before?.near == true && ELLIPSIS.containsMatchIn(f)) && !ME.containsMatchIn(f)
        val ready = subject != null && !subject.soft && (subject.pt.any { "{w}" in it } && theme != Theme.FIGHT || theme in setOf(Theme.LOSS, Theme.MISSING, Theme.PET))
        // o que o chefe faz e o amigo que vai embora mexem com quem fala
        val mine = who != null && (area == Area.FAMILY || area == Area.LOVE || area == Area.WORK && "chefe" in who || area == Area.FRIENDS && "amig" in who)
        if ('?' !in text && who != null && !PET.containsMatchIn(fold(who)) && !mine && !ready && (follows || owner == Owner.NEAR && who(text) != null)) {
            val now = area ?: before?.area.takeIf { follows }
            val lines = (NEARBY[now] ?: NEARBY_ANY).getValue(tone ?: Mood.PLAIN)
            return Turn(line(lines, who, random), Thread(Theme.TALK, who, (before?.step ?: 0) + 1, now, near = true))
        }
        fun from(area: Area, step: Int) = Turn(line(area.lines(tone!!), who(text), random), Thread(Theme.TALK, who(text), step, area))
        if (before != null) {
            val bad = before.theme.heavy
            // no meio de um assunto pesado, outro sinal de tristeza é o mesmo assunto
            val same = theme == before.theme || subject == null || subject.soft || bad && theme in setOf(Theme.LIGHT, Theme.HOBBY) || bad && theme?.heavy == true && theme !in setOf(Theme.LOSS, Theme.FIGHT, Theme.HEALTH) && before.theme != Theme.SAD
            if (bad && BETTER.containsMatchIn(f)) return Turn(SmallTalk.pick(listOf("Que alívio! Fico contente em saber. E como você está agora?", "Que bom que melhorou! Isso tira um peso."), random), Thread(Theme.LIGHT))
            if (before.theme == Theme.FIGHT && ACT.containsMatchIn(f)) return Turn("Boa ideia. Escolha um momento calmo e comece dizendo como você se sentiu. Depois me conta como foi?", before.copy(who = who, step = before.step + 1))
            if (!bad && (linked || area == null || area == before.area) && WORSE.containsMatchIn(f)) return Turn(SmallTalk.pick(listOf("Acontece. Na próxima sai melhor. O que você faria diferente?", "Poxa, que pena. Mas valeu a tentativa."), random), before.copy(step = before.step + 1))
            // não comemora o que não entendeu
            if (!bad && area == null && subject == null && DOWN.containsMatchIn(f)) return Turn(SmallTalk.pick(listOf("Entendi. E como você se sente com isso?", "Imagino. Isso te incomoda muito?"), random), before.copy(who = who))
            if (UNSURE.matches(f)) return Turn(SmallTalk.pick(listOf("Tudo bem não saber agora. Não precisa resolver tudo hoje.", "Tudo bem, não precisa ter a resposta já."), random), before.copy(who = who))
            // um assunto leve não prende: "acabou a luz" não é mais sobre o elogio do chefe
            if (!bad && area == null && subject == null && Regex("$LEAD(?:estou|to|tou|vou|quero|queria|odeio|comprei|comecei|acabou)\\b").containsMatchIn(f)) shape(f)?.let { return Turn(SmallTalk.pick(it, random), Thread(Theme.TALK, who(text))) }
            // outro assunto, e a frase não se liga à anterior: muda junto com a pessoa
            if (area != null && !known && area != before.area && area !in NEAR[before.theme].orEmpty() && !linked) return from(area, 0)
            // "o vizinho novo é muito educado", depois de uma saudade: outra pessoa, outra conversa
            if (bad && before.theme != Theme.HEALTH && subject == null && !linked && (area !in NEAR[before.theme].orEmpty() || tone != Mood.BAD) && SAYS.containsMatchIn(f) && !Regex("^(?:(?:hoje|ontem) )?(?:eu|a gente)\\b").containsMatchIn(f) && who(text).let { it == null || it != before.who }) return reply(text, null, random)
            // no meio de um desabafo, uma boa notícia também é bem-vinda
            if (bad && !known && area != null && tone == Mood.GOOD && !linked) return from(area, 0)
            if (subject?.own == true && theme != null && theme != before.theme && area != null && area !in NEAR[before.theme].orEmpty() && !linked) return Turn(line(subject.pt, who(text), random), Thread(theme, who(text)))
            if (!known && !bad && read != null) {
                val now = area ?: before.area.takeIf { linked }
                if (now != null && (before.area != null || before.theme in setOf(Theme.TALK, Theme.LIGHT, Theme.GOOD) || tone == Mood.BAD || area != null && before.step > 0)) return from(now, before.step + 1).let { Turn(it.text, it.thread!!.copy(who = who)) }
                if (before.theme in setOf(Theme.TALK, Theme.GOOD, Theme.LIGHT) || before.step >= before.theme.steps.size) return Turn(SmallTalk.pick(ECHO.getValue(tone!!), random), before.copy(who = who, step = before.step + 1, area = before.area.takeIf { linked }))
            }
            if (same) {
                if (before.theme == Theme.LOSS && theme == Theme.MISSING) return Turn("Essa saudade é do tamanho do carinho que vocês tinham. Que lembrança te faz sorrir?", before.copy(who = who, step = before.step + 1))
                val lines = before.theme.steps.getOrNull(before.step) ?: CLOSING
                return Turn(line(lines, who, random), before.copy(who = who, step = before.step + 1))
            }
        }
        if (area != null && !known && '?' !in text) return from(area, 0)
        // "descansa e bebe água" é para quem fala, e não para o filho com febre
        if (theme == Theme.HEALTH && area == Area.HEALTH && subject.own.not() && who(text) != null) return Turn(line(area.lines(Mood.BAD), who, random), Thread(theme, who(text)))
        if (subject == null && '?' !in text && read != null && read.clear >= .8f && read.tone != Mood.PLAIN) return Turn(SmallTalk.pick(ECHO.getValue(read.tone), random), Thread(Theme.TALK, who(text)))
        if (subject == null || theme == null) return Turn(
            SmallTalk.pick(shape(f).takeIf { subject == null && '?' !in text } ?: return Turn(SmallTalk.reply(text, Lang.PT, random), before), random), Thread(Theme.TALK, who(text)))
        return Turn(line(subject.pt, who(text), random), Thread(theme, who(text)))
    }

    private fun shape(f: String) = SHAPES.firstOrNull { it.first.containsMatchIn(f) }?.second

    /** Com alguém na conversa, valem primeiro as falas que o citam. */
    private fun line(from: List<String>, who: String?, random: Random): String {
        val about = from.filter { "{w}" in it }
        val fit = if (who != null && from.any { "{e}" in it }) from else if (who != null && about.isNotEmpty()) about else from - about.toSet()
        return SmallTalk.pick(fit, random).replace("{w}", who.orEmpty()).replace("{e}", if (who?.startsWith("sua") == true) "ela" else "ele")
            .replace(Regex("(?<=[.!?] )\\p{Ll}")) { it.value.uppercase() }.replaceFirstChar(Char::uppercase)
    }

    private fun plain(text: String) = fold(text).replace(Regex("[,!.;]+"), " ").replace(Regex("\\s+"), " ").trim()
}
