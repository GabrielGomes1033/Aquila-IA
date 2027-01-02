package ai.aquila.celular

import android.content.Context
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.exp
import kotlin.math.sqrt

enum class Mood { GOOD, BAD, PLAIN }

/**
 * A rede neural da própria AQUILA, três pequenas que votam juntas: lê uma frase e diz o assunto e o tom. Foi treinada do zero, só com as frases de treino/, por treino/treinar.py.
 * Ela não escreve respostas: escolhe de qual grupo de [Area] a resposta sai. Roda no celular, sem internet, e não guarda o que lê.
 */
object Mind {
    /** [sure] e [clear]: a certeza do assunto e a do tom, de 0 a 1. */
    class Reading(val area: Area?, val sure: Float, val tone: Mood, val clear: Float)

    private class Layer(val scale: Float, val data: ByteArray)
    private class Net(val buckets: Int, val width: Int, val areas: List<Area?>, val voters: List<List<Layer>>)

    @Volatile private var net: Net? = null

    fun load(context: Context) {
        if (net == null) synchronized(this) { if (net == null) net = context.assets.open("mente.bin").use(::read) }
    }

    private fun read(from: InputStream): Net {
        val b = ByteBuffer.wrap(from.readBytes()).order(ByteOrder.LITTLE_ENDIAN)
        check(b.int == 0x324D5141) { "mente.bin" } // "AQM2"
        val buckets = b.int; val width = b.int; val middle = b.int; val count = b.int; val voters = b.int
        val names = String(ByteArray(b.int).also(b::get)).split(',')
        val tones = Mood.entries.size
        val sizes = listOf(buckets * width, width * middle, middle, middle * count, count, middle * tones, tones)
        return Net(buckets, width, names.map { name -> Area.entries.find { it.label == name } }, List(voters) { sizes.map { Layer(b.float, ByteArray(it).also(b::get)) } })
    }

    /** Pedaços da frase: palavras, pares e pedaços de 4 e 5 letras. Precisa ser igual a pistas() de treinar.py. */
    private fun clues(text: String, buckets: Int): Set<Int> {
        val words = Regex("[a-z0-9]+").findAll(fold(text)).map { it.value }.toList()
        val found = HashSet<Int>()
        fun add(clue: String) {
            var h = -2128831035
            for (c in clue) h = (h xor c.code) * 16777619
            found += Integer.remainderUnsigned(h xor (h ushr 15), buckets)
        }
        words.forEach { add("p$it") }
        words.zipWithNext { a, b -> add("d$a $b") }
        for (word in words) if (word.length > 3) "<$word>".let { w -> for (n in 4..5) for (i in 0..w.length - n) add("l" + w.substring(i, i + n)) }
        return found
    }

    /** [about]: o assunto da conversa. Ele pesa na leitura, porque quem conversa costuma continuar no mesmo assunto. */
    fun read(text: String, about: Area? = null): Reading? {
        val net = net ?: return null
        val clues = clues(text, net.buckets).ifEmpty { return null }
        val votes = net.voters.map { vote(it, clues, net.width) }
        val areas = mean(votes.map { it.first })
        if (about != null) {
            areas[net.areas.indexOf(about)] *= STAY
            val sum = areas.sum()
            for (i in areas.indices) areas[i] /= sum
        }
        val tones = mean(votes.map { it.second })
        val a = areas.indices.maxBy { areas[it] }
        val t = tones.indices.maxBy { tones[it] }
        return Reading(net.areas[a], areas[a], Mood.entries[t], tones[t])
    }
    private const val STAY = 5f

    private fun mean(votes: List<FloatArray>) = FloatArray(votes[0].size) { i -> votes.sumOf { it[i].toDouble() }.toFloat() / votes.size }

    private fun vote(layers: List<Layer>, clues: Set<Int>, width: Int): Pair<FloatArray, FloatArray> {
        val (table, w1, b1, wa, ba) = layers
        val x = FloatArray(width)
        for (c in clues) for (i in x.indices) x[i] += table.data[c * width + i]
        val size = table.scale / sqrt(clues.size.toFloat())
        for (i in x.indices) x[i] *= size
        val h = dense(x, w1, b1).also { for (i in it.indices) if (it[i] < 0) it[i] = 0f }
        return soft(dense(h, wa, ba)) to soft(dense(h, layers[5], layers[6]))
    }

    private fun dense(x: FloatArray, w: Layer, b: Layer) = FloatArray(b.data.size) { j ->
        var sum = 0f
        for (i in x.indices) sum += x[i] * w.data[i * b.data.size + j]
        sum * w.scale + b.data[j] * b.scale
    }

    private fun soft(z: FloatArray): FloatArray {
        val top = z.max()
        val e = FloatArray(z.size) { exp(z[it] - top) }
        val sum = e.sum()
        return FloatArray(z.size) { e[it] / sum }
    }
}

/** Os assuntos da [Mind] e o que dizer em cada tom. Toda fala precisa servir a qualquer frase do assunto com aquele tom. */
enum class Area(val label: String, private val good: List<String>, private val bad: List<String>, private val plain: List<String>) {
    WORK("trabalho",
        listOf("Que bom ver o trabalho dando certo! Como você se sentiu?", "Isso é mérito seu também. O que vem agora?", "Boa! Um dia desses no trabalho anima a semana."),
        listOf("Isso no trabalho desgasta demais. Dá para conversar com alguém lá?", "Isso cansa mesmo. Faz tempo que é assim?", "Que situação chata. O que você gostaria de fazer a respeito?", "Trabalho assim pesa até em casa. Como você tem lidado?"),
        listOf("Entendi. E como anda o trabalho de modo geral?", "E você gosta do que faz lá?", "Dia de trabalho, então. Muita coisa para dar conta?")),
    STUDY("estudo",
        listOf("Que bom! Isso faz diferença para quem estuda.", "Que bom! É gostoso quando o estudo flui. O que você mais gosta nele?", "Muito bom! E o que você está achando mais interessante?"),
        listOf("Estudar às vezes cansa mesmo. Qual parte está mais difícil?", "Isso desanima, mas não diz o quanto você é capaz. Dá para pedir ajuda a alguém?", "Poxa. Dividir em partes pequenas costuma ajudar. Por onde você começaria?"),
        listOf("E como estão indo os estudos?", "Está gostando do que estuda?", "Legal! E o que você mais quer aprender?")),
    MONEY("dinheiro",
        listOf("Que alívio para o bolso! Já tem um destino para ele?", "Muito bem, isso dá uma tranquilidade boa.", "Boa! Ver as contas em ordem tira um peso."),
        listOf("Dinheiro apertado tira o sono. O que é mais urgente agora?", "Está difícil para muita gente. O que mais ajudaria agora?", "Que aperto. Anotar o que entra e o que sai já ajuda a enxergar uma saída."),
        listOf("Organizar o dinheiro dá trabalho, mas ajuda. Como estão as contas?", "Se tiver uma data para isso, me peça um lembrete.", "Entendi. É algo que te preocupa ou está tranquilo?")),
    HEALTH("saude",
        listOf("Que alívio! Saúde em primeiro lugar.", "Que notícia boa! E como está a recuperação?", "Fico contente em saber. Continue se cuidando."),
        listOf("Poxa, espero que melhore logo. Está assim faz tempo?", "Isso preocupa. Já deu para ver um médico?", "Cuide bem disso. Se piorar, procure atendimento sem demora.", "Sinto muito. Tem alguém ajudando vocês nisso?"),
        listOf("Certo. Se tiver horário, me peça um lembrete para não esquecer.", "Entendi. E como estão as coisas agora?", "E como foi, ou como está se sentindo?")),
    GRIEF("luto",
        listOf("Que lembrança bonita de guardar.", "Dá para sentir o carinho no que você conta."),
        listOf("Sinto muito, de verdade. Quer me contar um pouco sobre quem se foi?", "Meus sentimentos. Uma perda assim mexe com tudo. Como você está hoje?", "Que dor grande. Não precisa ser forte o tempo todo. Tem alguém com você?"),
        listOf("Sinto muito. Como você está hoje?", "Estou aqui, pode falar no seu tempo.")),
    FAMILY("familia",
        listOf("Que delícia ter família assim por perto.", "Dá para sentir o carinho. O que vocês mais gostam de fazer juntos?", "Momento assim vira lembrança boa. Me conta mais um pouco?"),
        listOf("Coisa de família mexe com a gente. Como você ficou com isso?", "Que situação delicada. Já deu para conversar com calma?", "Família também cansa às vezes. O que você gostaria que fosse diferente?"),
        listOf("E vocês se dão bem?", "Família sempre tem história. O que mais você quer contar?", "Que legal. Vocês se veem bastante?")),
    LOVE("amor",
        listOf("Que coisa boa de ouvir! O que mais te encanta nisso?", "O amor está no ar! E como você está se sentindo?", "Que lindo. Momento assim merece ser aproveitado."),
        listOf("Sinto muito, isso machuca. Como você está agora?", "Coração assim dói mesmo. Você conseguiu falar sobre isso com a pessoa?", "Que difícil. Vá no seu tempo, sem decidir nada no calor da hora."),
        listOf("Hum, me conta mais dessa história!", "E o que o seu coração diz?", "Entendi. E como você se sente com isso?")),
    FRIENDS("amizade",
        listOf("Amizade boa é um tesouro! Faz tempo que vocês se conhecem?", "Que gostoso! Gente assim faz bem.", "Que carinho! O que vocês aprontaram?"),
        listOf("Dói quando é com amigo. Como você ficou?", "Poxa, isso deixa um vazio. Vocês ainda se falam?", "Chato sentir isso. Que tal chamar alguém para um café esta semana?"),
        listOf("E como estão essas amizades?", "É bom ter com quem conversar. Vocês ainda se falam bastante?", "Entendi. E como vocês se conheceram?")),
    FOOD("comida",
        listOf("Hum, deu até água na boca! O que tinha de melhor?", "Comida boa muda o dia! Repetiu?", "Que delícia! Foi você que escolheu ou foi surpresa?"),
        listOf("Ah, que pena! Deu para salvar alguma coisa?", "Comida assim tira o gosto do dia. Comeu outra coisa depois?", "Que decepção, ainda mais com fome."),
        listOf("Hum, boa pedida! Você gosta?", "E qual é o seu prato preferido?", "Gosto de saber. Você costuma cozinhar?")),
    PETS("bicho",
        listOf("Que fofura! Bicho alegra a casa, não é?", "Que amor! Ele é muito apegado a você?", "Que bom! Essa companhia não tem preço."),
        listOf("Ai, que preocupação. Faz tempo que isso começou?", "Coitadinho! Se não melhorar logo, vale falar com um veterinário.", "Bicho é da família, dá para entender como você ficou."),
        listOf("E ele se comporta bem?", "Cuidar de bicho dá trabalho, mas vale. Como ele é?", "Adoro essas histórias. Qual é a maior arte que ele já fez?")),
    HOME("casa",
        listOf("Que gostoso ver a casa do jeito que a gente quer!", "Ficou com vontade de mostrar para todo mundo, não é?", "Muito bom! Casa arrumada descansa a cabeça."),
        listOf("Ai, que dor de cabeça! Já tem como resolver?", "Problema em casa nunca vem na hora boa. Deu muito trabalho?", "Que chatice. Tem alguém que possa dar uma mão?"),
        listOf("Casa sempre tem o que fazer. Falta muito?", "Com música, essa parte fica mais leve. Quer que eu toque alguma?", "Entendi. E você gosta de ficar em casa?")),
    TRAFFIC("transito",
        listOf("Boa! Agora é aproveitar com cuidado.", "Que boa notícia! Isso facilita muito o dia a dia.", "Que conquista boa! Vai estrear para onde?"),
        listOf("Ninguém merece. Conseguiu chegar bem?", "Que estresse! Atrapalhou muito o seu dia?", "Isso acaba com a paciência. E agora, já se resolveu?"),
        listOf("Boa viagem até lá. Falta muito?", "Vai com calma. Posso te fazer companhia no caminho.", "E o caminho, costuma ser tranquilo?")),
    WEATHER("clima",
        listOf("Que delícia de tempo! Vai aproveitar?", "Dia assim melhora o humor, não é?", "Tempo bom pede um passeio. Tem algum plano?"),
        listOf("Tempo assim desanima. Está conseguindo se proteger?", "Que tempo difícil! Atrapalhou seus planos?", "Tomara que mude logo. Se quiser a previsão, é só pedir."),
        listOf("E você prefere calor ou frio?", "O tempo anda mudando mesmo. Vai sair ou ficar em casa?", "Se quiser, eu vejo a previsão para você.")),
    LEISURE("lazer",
        listOf("Que bom! O que você mais gostou?", "Adoro quando algo prende a gente assim. Você recomenda?", "Que programa gostoso! Faz quanto tempo que você curte isso?"),
        listOf("Que decepção. O que faltou?", "Poxa, perder tempo com isso é chato. O que você prefere?", "Acontece. Quer que eu conte uma história para compensar?"),
        listOf("E está gostando?", "Boa escolha para relaxar. É do tipo que você gosta?", "Legal! Que outros você curte?")),
    SPORT("esporte",
        listOf("Aí sim! Deve ter sido emocionante.", "Que energia boa! Como foi?", "Parabéns pelo esforço! Já pensa no próximo?"),
        listOf("Poxa, isso dói no torcedor e em quem joga. O que deu errado?", "Faz parte, mas chateia. Na próxima vai!", "Que pena. Como você ficou depois?"),
        listOf("Boa! Você acompanha sempre?", "Movimento faz bem. Faz tempo que você gosta disso?", "E qual é o seu palpite?")),
    TRAVEL("viagem",
        listOf("Que maravilha! O que mais te marcou, ou o que mais quer ver?", "Viajar renova a gente. Vai com quem?", "Já fiquei com vontade de conhecer! Me conta mais."),
        listOf("Que frustração, ainda mais depois de planejar. Dá para remarcar?", "Ai, viagem com problema cansa em dobro. Como você está resolvendo?", "Que chato. Alguém já te deu uma solução?"),
        listOf("E está animado com isso?", "Já imagino você lá! O que mais quer ver?", "Boa! É a primeira vez que vai?")),
    PARTY("festa",
        listOf("Que lindo! Dá para imaginar a alegria.", "Que momento especial! Quem estava junto, ou vai estar?", "Festa boa fica na memória. Qual parte você mais gosta?"),
        listOf("Ah, que triste. Você esperava tanto por isso?", "Poxa, a gente cria expectativa e dói mesmo. Como você ficou?", "Que pena. Você merecia uma comemoração bonita."),
        listOf("E como estão os preparativos?", "Festa dá trabalho, mas vale. Falta muita coisa?", "Que bom ter isso pela frente. Vai muita gente?")),
    TIRED("cansaco",
        listOf("Que bom, descansar muda tudo!", "Corpo descansado, dia melhor. Já sabe o que vai fazer hoje?"),
        listOf("Seu corpo está pedindo uma pausa. Dá para descansar um pouco hoje?", "Que cansaço. Alguma coisa está tirando o seu sono?", "Imagino como está puxado. O que dá para deixar para amanhã?"),
        listOf("Descansa bem. Se quiser, me peça um alarme.", "E dormiu bem?", "Um tempinho quieto faz bem.")),
    LOOKS("aparencia",
        listOf("Que bom se olhar e gostar! Isso muda o dia.", "Arrasou! Alguém já reparou?", "Adorei saber. Foi ideia sua?"),
        listOf("A gente costuma ser duro demais com o espelho. Você é bem mais do que isso.", "Que chato. A boa notícia é que dá para mudar com o tempo.", "Entendo o incômodo. Alguém falou alguma coisa ou é você que sente?"),
        listOf("E já tem uma ideia de como quer ficar?", "Vai ser para alguma ocasião?", "O que faz você se sentir bem conta mais. Do que você gosta?")),
    SHOPPING("compras",
        listOf("Que boa compra! Já estreou?", "Adoro essa sensação de coisa nova. Era o que você queria?", "Boa! Foi um presente para você?"),
        listOf("Que raiva! Dá para trocar ou pedir o dinheiro de volta?", "Ai, que chato. A loja respondeu alguma coisa?", "Que chateação. Já pensou no que vai fazer?"),
        listOf("Se tiver dia certo para isso, me peça um lembrete.", "É para você ou para alguém?", "Tomara que dê tudo certo com isso.")),
    FEELING("sentimento",
        listOf("Que bom ouvir isso! O que ajudou a ficar assim?", "Fico feliz por você. Aproveita esse momento.", "Dá para sentir daqui. Que dure bastante!"),
        listOf("Sinto muito que esteja assim. O que mais está pesando?", "Obrigada por me contar. Quer falar do que aconteceu?", "Deve ser difícil carregar isso. Tem alguém de confiança com quem você possa falar?"),
        listOf("E o que passa pela sua cabeça?", "Às vezes faz bem parar e pensar. Foi alguma coisa que aconteceu?", "Entendi. Quer conversar sobre isso?")),
    TROUBLE("problema",
        listOf("Que alívio que se resolveu!", "Ufa! Agora dá para respirar."),
        listOf("Que susto! Você está bem?", "Sinto muito, que situação. Como estão as coisas agora?", "Que situação difícil. Tem alguém te ajudando?"),
        listOf("E como isso ficou?", "Entendi. Isso ainda te preocupa?")),
    DREAM("sonho",
        listOf("Que conquista! Você lutou por isso. Como se sente?", "Que lindo ver um sonho virando realidade!", "Isso merece ser comemorado. Qual foi a parte mais difícil?"),
        listOf("Que pena. Um sonho pode mudar de caminho sem acabar. O que mais pesou?", "Dá para entender o desânimo. Existe uma versão menor dele para começar?", "Nunca é tarde para tentar de novo, no seu tempo."),
        listOf("Que sonho bonito! Como você imagina ele pronto?", "Gostei. Qual seria o primeiro passo, bem pequeno?", "E o que te fez querer isso?")),
    KIDS("crianca",
        listOf("Que fofura! Esses momentos passam rápido, aproveita.", "Que orgulho! Como você ficou na hora?", "Criança feliz ilumina a casa toda."),
        listOf("Dá trabalho mesmo, e cansa. Você tem com quem dividir?", "É uma fase difícil. O que costuma acalmar?", "Ninguém acerta sempre com criança. Você está fazendo o que pode."),
        listOf("E como estão as crianças?", "Cada idade tem sua graça. Do que gostam de brincar?", "Que bom. Sobra um tempinho para você também?")),
    TECH("tecnologia",
        listOf("Que bom que funcionou! Você leva jeito.", "Ufa, tecnologia quando ajuda é ótima.", "Boa! Foi difícil?"),
        listOf("Que raiva quando isso acontece! Já tentou desligar e ligar de novo?", "Ai, na pior hora, não é? Perdeu alguma coisa importante?", "Que chato. Tem alguém que entenda disso por perto?"),
        listOf("E está dando certo?", "Essas coisas pedem paciência. Precisa de alguma ajuda?", "Legal. Usa mais para trabalho ou para diversão?"));

    fun lines(tone: Mood) = when (tone) { Mood.GOOD -> good; Mood.BAD -> bad; Mood.PLAIN -> plain }
}
