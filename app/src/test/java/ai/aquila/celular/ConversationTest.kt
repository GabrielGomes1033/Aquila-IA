package ai.aquila.celular

import android.app.Application
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.time.LocalDateTime

/** Conversas inteiras, sem o modelo de IA: resources/conversas.txt e conversa-solta.txt. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ConversationTest {
    private lateinit var app: Application
    private val now = LocalDateTime.of(2026, 12, 31, 10, 0)
    /** Servem para qualquer frase, e por isso mostram que ela não entendeu. */
    private val generic = setOf(
        "Entendi. Me conta mais.", "Estou te ouvindo, pode continuar.", "Certo. Quer me contar mais sobre isso?", "Entendi. E o que mais?", "Certo. Me conta mais.", "Certo.",
        "Pode continuar. Se quiser que eu procure algo, comece com \"pesquisa\".",
        "Essa eu não sei responder. E você, o que acha?", "Não sei dizer. Se for para eu procurar, comece com \"pesquisa\".", "Boa pergunta, mas essa eu fico devendo.",
    )

    @Before fun setUp() { app = RuntimeEnvironment.getApplication(); Session.reset(1) }
    private fun brain() = Brain(app, Prefs(app).apply { city = "Santos"; lang = Lang.PT }, Reminders(app))
    private fun lines(file: String) = javaClass.getResource("/$file")!!.readText().lines().map(String::trim).filter { !it.startsWith("#") }

    private fun say(brain: Brain, text: String): String {
        val reply = brain.answer(text, now)
        val question = reply.question ?: return reply.text
        return if (question.chat) question.ready ?: SmallTalk.reply(question.text, Lang.PT) else "PESQUISA ${question.text}"
    }
    private fun bad(said: String) = said in generic || said.startsWith("PESQUISA") || "pesquise" in said

    @Test fun wholeConversations() = talk("conversas.txt")
    @Test fun unseenConversations() = talk("conversas-novas.txt")
    @Test fun lastConversations() = talk("conversas-finais.txt")
    @Test fun phoneConversation() = talk("conversas-celular.txt", 15)
    @Test fun freshConversations() = talk("conversas-ineditas.txt")

    /** Desabafar não pode atrasar um pedido de ajuda, uma ação ou uma pesquisa. */
    @Test fun conversationNeverHidesWhatMatters() {
        for (start in listOf("estou triste", "briguei com minha mãe", "meu cachorro morreu ontem", "não consigo dormir")) {
            fun after(text: String) = brain().let { say(it, start); it.answer(text, now) }
            for (text in listOf("quero morrer", "não quero mais viver", "penso em me matar")) assertEquals("$start / $text", Lines.crisis(Lang.PT), after(text).text)
            assertEquals(Lines.urgent(Lang.PT), after("estou com dor no peito e falta de ar").text)
            assertEquals("quem descobriu o Brasil?", after("quem descobriu o Brasil?").question?.text)
            assertEquals(false, after("quem descobriu o Brasil?").question?.chat)
            assertEquals("por que o céu é azul?", after("por que o céu é azul?").question?.text)
            assertTrue(after("timer de 10 minutos").open != null)
            assertTrue("conta não", "10" in after("quanto é 5 mais 5").text)
        }
    }

    /** Notícia ruim não recebe festa nem "o que você achou?". */
    @Test fun neverCelebratesBadNews() {
        for (text in listOf("minha avó está com alzheimer", "meu filho quebrou o braço", "meus pais estão se separando", "tirei nota baixa na prova", "não passei no concurso", "fui assaltado hoje", "bati o carro", "meu avô está internado",
            "perdi o emprego", "minha irmã não fala comigo", "meu cachorro fugiu", "minha mãe está com câncer", "levei uma bronca do chefe", "meu amigo me deve dinheiro", "meu joelho voltou a doer", "meu marido esqueceu nosso aniversário de casamento", "minha irmã perdeu o emprego", "minha filha brigou com a melhor amiga", "minha perna piorou", "meu óculos sumiu", "meu pai está com muita dor"))
            repeat(8) {
                val b = brain()
                for (said in listOf(say(b, text), say(b, "foi muito difícil"))) assertFalse("$text => $said", Regex("parabens|alegria|que bom|coisa boa|amor esta no ar|achou|delicia|comemorar|noticia boa|legal").containsMatchIn(fold(said)))
            }
    }

    @Test fun knowsWhoseNewsItIs() {
        val wrong = lines("de-quem.txt").filter { it.isNotEmpty() }.mapNotNull { line ->
            val (wanted, text) = line.split('|')
            val found = when (Conversation.owner(text)) { Conversation.Owner.ME -> "EU"; Conversation.Owner.NEAR -> "PERTO"; Conversation.Owner.OTHER -> "OUTRO" }
            if (found == wanted) null else "$text => $found"
        }
        wrong.forEach { println("  DE QUEM $it") }
        assertTrue(wrong.joinToString("\n"), wrong.isEmpty())
    }

    @Test fun remembersWhoAndForgetsOnRequest() {
        val b = brain()
        say(b, "briguei com minha mãe")
        // a tela pode ser recriada no meio da conversa
        val copy = brain().apply { state = b.state }
        assertTrue("sua mãe" in say(copy, "ela não me escuta"))
        say(copy, "não quero falar disso")
        assertFalse((1..4).any { "mãe" in say(copy, "sim") })
        // perder um objeto não é luto, e "ela não sabe" não é ofensa
        for (text in listOf("perdi minha carteira", "perdi minha chave")) repeat(4) { assertFalse(text, "perda" in say(brain(), text) || "se foi" in say(brain(), text)) }
        assertTrue("into muito" in say(brain(), "perdi minha avó"))
        val love = brain().also { say(it, "estou apaixonado") }
        assertFalse("prendendo" in say(love, "ela não sabe"))
        val hi = brain().also { say(it, "oi, tudo bem?") }
        assertTrue("Que bom" in say(hi, "tudo bem também"))
    }

    /** As falas são sorteadas: [times] vezes, para não passar por sorte. */
    private fun talk(file: String, times: Int = 1) {
        val wrong = sortedSetOf<String>()
        var total = 0
        repeat(times) { time ->
            var brain = brain()
            for (line in lines(file)) {
                if (line.isEmpty()) { brain = brain(); if (time == 0) println(); continue }
                val (text, wanted) = line.split("|", limit = 2)
                val said = say(brain, text)
                if (time == 0) { total++; println("  - $text\n      $said") }
                if (bad(said) || wanted != "-" && !Regex(wanted).containsMatchIn(fold(said))) wrong += "$text => $said"
            }
        }
        println("$file ${total - wrong.size} de $total"); wrong.forEach { println("  X $it") }
        assertTrue(wrong.joinToString("\n"), wrong.isEmpty())
    }

    @Test fun looseSentences() {
        val all = lines("conversa-solta.txt").filter { it.isNotEmpty() }
        val wrong = all.mapNotNull { text -> say(brain(), text).let { if (bad(it)) "$text => $it" else null } }
        all.forEach { println("  - $it => ${say(brain(), it)}") }
        println("SOLTAS ${all.size - wrong.size} de ${all.size}"); wrong.forEach { println("  X $it") }
        assertTrue(wrong.joinToString("\n"), wrong.isEmpty())
    }
}
